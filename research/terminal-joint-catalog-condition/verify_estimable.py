from pathlib import Path
import ast,hashlib,json,math,struct,collections
import numpy as np
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes())
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','factor_ldl','whiten','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef)and x.name in names];assert len(func)==len(names);exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'))
exp=120/86400
known=collections.defaultdict(list)
raw=read(p/'KNOWN.tsv','d3a77634d06ebe66ec3078c63a43f333188bc1ecc90101033c612ef5197332b1')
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
 for s in (p/(side+'.estimable.tsv')).read_text().splitlines():
  di,gid,j,ph,count,*v=s.split('\t');k=(int(di),int(gid),int(j),float(ph));assert k not in kt;kt[k]=(int(count),None if v==['UNAVAILABLE']else np.array(list(map(float,v))))
 assert len(kt)==882
 out={};errors=np.zeros(4);nested_error=0.
 for di,(c,y,e,g) in data.items():
  specs=[(gid,per,t+ph*per,h,ph)for gid,rank,per,t,h in clocks[di]for ph in phases]
  T=np.column_stack([avg_profile(g,per,t,h/24)for gid,per,t,h,ph in specs]);assert np.all((T>=0)&(T<=1))
  P=np.column_stack([avg_profile(g,per,t,h/24)for gid,rank,per,t,h in clocks[di]])
  assert all(specs[k][0]==clocks[di][k//3][0]for k in range(len(specs)))
  N=np.column_stack([avg_profile(g,per,t,h/24)for per,t,h in known[di]])
  N=N[:,np.any(N!=0,axis=0)]
  X=np.column_stack([np.ones(len(c)),c-c[0],y,-P,-N,-T])
  for j,(amp,tau)in enumerate(models):
   U,V,D,phi=factors(g,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi)
   Z=whiten(X,U,dd,w,phi);Q0,R0=np.linalg.qr(Z[:,:2],mode='reduced');Y=Z[:,2];res0=Y-Q0@(Q0.T@Y);base_chi=float(res0@res0)
   for k,(gid,per,t,h,ph)in enumerate(specs):
    count=int((T[:,k]>0).sum());kc,kv=kt[(di,gid,j,ph)];assert kc==count,(side,di,gid,j,ph,kc,count)
    key=(di,gid,j,ph)
    if count==0 or count==len(c):
     assert kv is None;out[key]=None;continue
    M=Z[:,[0,1,k//3+3,*range(3+P.shape[1],3+P.shape[1]+N.shape[1]),k+3+P.shape[1]+N.shape[1]]];Q,R=np.linalg.qr(M,mode='reduced')
    if kv is None:
     norms=np.linalg.norm(M,axis=0)
     if np.all(norms>0):
      normalized=M/norms;Rz=np.linalg.qr(normalized,mode='reduced')[1];assert np.min(np.diag(Rz)**2)<=128*np.spacing(1.),(side,di,gid,j,ph,np.min(np.diag(Rz)**2))
     out[key]=None;continue
    assert np.linalg.matrix_rank(M)==M.shape[1];beta=np.linalg.solve(R,Q.T@Y);Ri=np.linalg.inv(R);C=Ri@Ri.T
    err=math.sqrt(C[-1,-1]);z=beta[-1]/err;gain=z*z
    Qp,Rp=np.linalg.qr(M[:,:-1],mode='reduced');resp=Y-Qp@(Qp.T@Y)
    res=Y-M@beta;nested=float(resp@resp)-float(res@res);assert math.isclose(nested,gain,abs_tol=1e-8,rel_tol=1e-9)
    a=M[:,-1]-Qp@(Qp.T@M[:,-1]);z2=float(a@resp/math.sqrt(a@a));assert math.isclose(z2,z,abs_tol=2e-10,rel_tol=1e-9)
    v=np.array([beta[-1],err,z,gain]);assert kv is not None and np.allclose(v,kv,atol=2e-10,rtol=1e-9)
    errors=np.maximum(errors,abs(v-kv));nested_error=max(nested_error,abs(nested-gain))
    out[key]={'depth':float(beta[-1]),'error':err,'z':z,'count':count}
 assert len(out)==882
 return out,dict(zip(['depth','error','signed_z','gain'],errors.tolist())),nested_error
a,ac=input_side('a');b,bc=input_side('b');assert ac==bc
A,ea,na=verify_side('a',a,ac);B,eb,nb=verify_side('b',b,bc)
assert set(A)==set(B)
def corr(v):
 if len(v)<2:return None
 u=np.asarray(v);x,y=u.T;xc=x-x.mean();yc=y-y.mean();den=math.sqrt(float(xc@xc)*float(yc@yc))
 if den==0:return None
 result=float(xc@yc/den)
 # Independent centered pair-sum identity (form using original sums).
 n=len(v);s=math.fsum(a*b for a,b in v)-math.fsum(x)*math.fsum(y)/n
 va=math.fsum(a*a for a in x)-math.fsum(x)**2/n;vb=math.fsum(b*b for b in y)-math.fsum(y)**2/n
 assert va>0 and vb>0 and math.isclose(result,s/math.sqrt(va*vb),abs_tol=1e-11,rel_tol=1e-10)
 return result
groups={}
for di in sorted(ac):
 for j in range(3):
  pairs=[];within=[];c=collections.Counter()
  for gid,rank,per,t,h in ac[di]:
   triple=[]
   for ph in phases:
    x,y=A[di,gid,j,ph],B[di,gid,j,ph];c['requested_pairs']+=1
    if x is None or y is None:
     c['A_unestimable']+=x is None;c['B_unestimable']+=y is None;continue
    v=(x['z'],y['z']);pairs.append(v);triple.append(v);c['finite_pairs']+=1;c['opposite_sign']+=v[0]*v[1]<0;c['both_positive']+=v[0]>0 and v[1]>0
    for z in (3,5):
     c[f'joint_positive_z{z}']+=min(v)>=z;c[f'joint_negative_z{z}']+=max(v)<=-z
   if len(triple)==3:
    tx,ty=np.asarray(triple).T;within.extend(zip(tx-tx.mean(),ty-ty.mean()));c['complete_geometry_triples']+=1
  groups[f'{di}_{j}']={'counts':{k:int(v)for k,v in c.items()},'same_phase_correlation':corr(pairs),'within_geometry_triple_centered_correlation':corr(within)}
# Keep every fitted instance present only as aggregate; no new source data exposed.
print(json.dumps({'scope':'CATALOG_CONDITIONED_ESTIMABLE_SUBSPACE_NOT_FAP','distinct_geometry_model_phase_pairs':len(A),'A_fit_count':sum(x is not None for x in A.values()),'B_fit_count':sum(x is not None for x in B.values()),'paired_finite':sum(A[k]is not None and B[k]is not None for k in A),'A_max_errors':ea,'B_max_errors':eb,'max_nested_gain_error':max(na,nb),'groups':groups,'protected_access':False,'actual_noise_covariance_estimated':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
