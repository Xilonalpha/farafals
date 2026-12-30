from pathlib import Path
import ast,hashlib,json,math,struct,collections
import numpy as np
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((base/'terminal-joint-catalog-condition/PLAN.json').read_bytes())
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','factor_ldl','whiten','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef)and x.name in names];assert len(func)==len(names);exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'))
exp=120/86400
known=collections.defaultdict(list)
raw=read(base/'terminal-joint-catalog-condition/KNOWN.tsv','d3a77634d06ebe66ec3078c63a43f333188bc1ecc90101033c612ef5197332b1')
for line in raw.decode().splitlines():
 di,tc,per,epoch,hours=line.split('\t');known[int(di)].append(tuple(map(float,(per,epoch,hours))))
assert {k:len(v)for k,v in known.items()}=={2:1,3:1,4:3}
phases=[.25,.5,.75];models=[(0,.02),(.0004,.02),(.001,.08)]
def input_side(side):
 raw=read(base/f'terminal-common-{side}-surface/INPUT.bin',plan[side.upper()+'_input_sha256'])
 assert raw[:4]==b'GBK1' and struct.unpack_from('>i',raw,4)[0]==3;i=8;data={}
 for _ in range(3):
  di,n=struct.unpack_from('>ii',raw,i);i+=8;rows=[];gg=[]
  for j in range(n):
   t,y,s,k=struct.unpack_from('>dddi',raw,i);i+=28
   native=np.frombuffer(raw,'>f8',count=k,offset=i).astype(float);i+=8*k;rows.append((t,y,s));gg.append(native)
  data[di]=(*np.array(rows).T,gg)
 m,=struct.unpack_from('>i',raw,i);i+=4;assert m==98
 clocks=collections.defaultdict(list)
 for _ in range(m):
  di,gid,rank,per,t,h=struct.unpack_from('>iiiddd',raw,i);i+=36;clocks[di].append((gid,rank,per,t,h))
 assert i==len(raw)
 return data,clocks
def verify_side(side,data,clocks):
    kt={}
    for s in (p/(side+'.tsv')).read_text().splitlines():
        di,gid,j,cond,count,*v=s.split('\t');k=(int(di),int(gid),int(j),int(float(cond)));assert k not in kt;kt[k]=(int(count),None if v==['UNAVAILABLE'] else np.array(list(map(float,v))))
    assert len(kt)==588
    out={};errors=np.zeros(4);maxinfoerr=0.
    for di,(c,y,e,g) in data.items():
        P=np.column_stack([avg_profile(g,per,t,h/24)for gid,rank,per,t,h in clocks[di]])
        N=np.column_stack([avg_profile(g,per,t,h/24)for per,t,h in known[di]])
        N=N[:,np.any(N!=0,axis=0)]
        X=np.column_stack([np.ones(len(c)),c-c[0],y,-N,-P])
        for j,(amp,tau)in enumerate(models):
            U,V,D,phi=factors(g,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi);Z=whiten(X,U,dd,w,phi);Y=Z[:,2];base=Z[:,:2]
            for k,(gid,rank,per,t,h)in enumerate(clocks[di]):
                count=int((P[:,k]>0).sum())
                for cond in (0,1):
                    key=(di,gid,j,cond);kc,kv=kt[key];assert kc==count
                    if count==0 or count==len(c):
                        assert kv is None;out[key]=None;continue
                    nuisance=np.column_stack([base,Z[:,3:3+N.shape[1]]]) if cond else base
                    primary=Z[:,3+N.shape[1]+k];M=np.column_stack([nuisance,primary]);Q,R=np.linalg.qr(M,mode='reduced')
                    if kv is None:
                        norms=np.linalg.norm(M,axis=0)
                        if np.all(norms>0):
                            Rz=np.linalg.qr(M/norms,mode='reduced')[1]
                            assert np.min(np.diag(Rz)**2)<=128*np.spacing(1.),(side,key,np.min(np.diag(Rz)**2))
                        out[key]=None;continue
                    assert np.linalg.matrix_rank(M)==M.shape[1];beta=np.linalg.solve(R,Q.T@Y);Ri=np.linalg.inv(R);C=Ri@Ri.T;err=math.sqrt(C[-1,-1]);z=beta[-1]/err
                    Qp=np.linalg.qr(nuisance,mode='reduced')[0];a=primary-Qp@(Qp.T@primary);res=Y-Qp@(Qp.T@Y);info=float(a@a);assert math.isclose(info,1/err**2,rel_tol=1e-8)
                    assert math.isclose(float(a@res)/math.sqrt(info),z,abs_tol=1e-8,rel_tol=1e-8)
                    v=np.array([beta[-1],err,z,z*z]);assert np.allclose(v,kv,atol=2e-9,rtol=1e-8),(side,key,v,kv)
                    errors=np.maximum(errors,abs(v-kv));out[key]=(float(kv[0]),float(kv[1]),float(kv[2]),info)
    counts={}
    for di in sorted(clocks):
        r=[]
        for gid,rank,per,t,h in clocks[di]:
            for j in range(3):
                x,v=out[di,gid,j,0],out[di,gid,j,1]
                if x is None or v is None:
                    r.append((x,v,None));continue
                q=(x[1]/v[1])**2;qi=v[3]/x[3];assert math.isclose(q,qi,rel_tol=1e-8);assert -1e-10<=q<=1+1e-9
                maxinfoerr=max(maxinfoerr,abs(q-qi));r.append((x,v,q))
        a=np.array([q for x,v,q in r if q is not None]);counts[str(di)]={'requests':len(r),'baseline_finite':sum(x is not None for x,v,q in r),'conditioned_finite':sum(v is not None for x,v,q in r),'paired':len(a),'lost_estimability':sum(x is not None and v is None for x,v,q in r),'info_loss_at_least_10pct':int((a<=.9).sum()),'info_loss_at_least_50pct':int((a<=.5).sum()),'info_loss_at_least_90pct':int((a<=.1).sum()),'relative_info_quantiles':np.quantile(a,[0,.25,.5,.75,1]).tolist() if len(a) else None,'baseline_z_ge_3_to_conditioned_below_3':sum(x is not None and v is not None and x[2]>=3 and v[2]<3 for x,v,q in r)}
    return counts,errors.tolist(),maxinfoerr
A,ac=input_side('a');B,bc=input_side('b');assert ac==bc
a,ea,ia=verify_side('a',A,ac);b,eb,ib=verify_side('b',B,bc)
print(json.dumps({'scope':'FIXED_CLOCK_CONDITIONAL_PRIMARY_INFORMATION_NOT_BLIND_SENSITIVITY_OR_FAP','A':a,'B':b,'A_errors':ea,'B_errors':eb,'max_information_ratio_error':max(ia,ib),'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True))
