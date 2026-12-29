from pathlib import Path
import ast,hashlib,json,math,struct,collections
import numpy as np
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes());receipt=json.loads((p/'INPUT_RECEIPT.json').read_bytes())
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
raw=read(p/'INPUT.bin',receipt['input_sha256'])
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','factor_ldl','whiten','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(func)==len(names);exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'))
exp=120/86400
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
 di,gid,rank,per,t,h=struct.unpack_from('>iiiddd',raw,i);i+=36;clocks[di].append((gid,per,t,h))
assert i==len(raw)
kt={}
for s in (p/'KOTLIN.tsv').read_text().splitlines():
 di,gid,j,count,*v=s.split('\t');kt[(int(di),int(gid),int(j))]=(int(count),None if v==['UNAVAILABLE'] else np.array(list(map(float,v))))
assert len(kt)==294
models=[(0,.02),(.0004,.02),(.001,.08)];out={};errors=np.zeros(4);nested_error=0.
for di,(c,y,e,g) in data.items():
 specs=clocks[di];T=np.column_stack([avg_profile(g,per,t,h/24) for gid,per,t,h in specs]);assert np.all((T>=0)&(T<=1))
 X=np.column_stack([np.ones(len(c)),c-c[0],y,-T])
 for j,(amp,tau) in enumerate(models):
  U,V,D,phi=factors(g,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi)
  Z=whiten(X,U,dd,w,phi)
  Q0,R0=np.linalg.qr(Z[:,:2],mode='reduced');Y=Z[:,2];res0=Y-Q0@(Q0.T@Y);base_chi=float(res0@res0)
  for k,(gid,per,t,h) in enumerate(specs):
   count=int((T[:,k]>0).sum());kc,kv=kt[(di,gid,j)];assert kc==count
   if count==0 or count==len(c):
    assert kv is None;out[gid,j]={'status':'NO_ESTIMABLE_TEMPLATE','count':count};continue
   M=Z[:,[0,1,k+3]];Q,R=np.linalg.qr(M,mode='reduced');beta=np.linalg.solve(R,Q.T@Y);Ri=np.linalg.inv(R);C=Ri@Ri.T
   err=math.sqrt(C[2,2]);z=beta[2]/err;gain=z*z
   res=Y-M@beta;nested=base_chi-float(res@res);assert math.isclose(nested,gain,abs_tol=1e-8,rel_tol=1e-9)
   # Independent Frisch-Waugh-Lovell projection identity.
   a=M[:,2]-Q0@(Q0.T@M[:,2]);z2=float(a@res0/math.sqrt(a@a));assert math.isclose(z2,z,abs_tol=2e-10,rel_tol=1e-9)
   v=np.array([beta[2],err,z,gain]);assert kv is not None and np.allclose(v,kv,atol=2e-10,rtol=1e-9)
   errors=np.maximum(errors,abs(v-kv));nested_error=max(nested_error,abs(nested-gain))
   out[gid,j]={'status':'RETURNED','count':count,'depth':float(beta[2]),'error':err,'signed_z':z,'conditional_delta_chi2':gain}

prior=json.loads(read(base/'terminal-common-a-surface/RESULT.json',plan['pins']['A_result']))
join=json.loads(read(base/'terminal-observed-route-join/RESULT.json',plan['pins']['actual_gate_join']))
gm={r['ordinal']:r for r in join['rows']};assert len(gm)==99
mapping={r['ordinal']:r for r in receipt['route_mapping']};assert len(mapping)==99
rows=[];counts=collections.Counter();bygroup=collections.defaultdict(collections.Counter)
def sign(x):return int(x>0)-int(x<0)
for a in prior['rows']:
 gid=a['geometry'];j=a['model'];r=mapping[a['ordinal']];assert gid==r['geometry'] and a['A']['status']=='RETURNED'
 b=out[gid,j];gate=gm[a['ordinal']];assert gate['repeat_and_morphology_pass']==a['actual_repeat_and_morphology_pass']
 c=collections.Counter(route_model_instances=1)
 row={'ordinal':a['ordinal'],'geometry':gid,'model':j,'tic':a['tic'],'pass':a['pass'],'lane':a['lane'],'rank':a['rank'],'A':a['A'],'B_primary_only':b,'B_joint_primary_signed_z':a['B_primary_signed_z'],'B_joint_status':a['B_status'],'actual_repeat_and_morphology_pass':a['actual_repeat_and_morphology_pass']}
 if b['status']=='RETURNED':
  aa=a['A'];z0=aa['signed_z'];z1=b['signed_z'];c['B_primary_measured']+=1;c['B_primary_positive']+=int(z1>0);c['B_primary_negative']+=int(z1<0);c['B_primary_zero']+=int(z1==0);c['AB_primary_opposite_sign']+=int(sign(z0)*sign(z1)<0)
  row['depth_B_minus_A']=b['depth']-aa['depth']
  row['conditional_difference_sd_upper_A_plus_B']=aa['error']+b['error']
  row['conditional_absolute_standardized_discrepancy_lower']=abs(row['depth_B_minus_A'])/row['conditional_difference_sd_upper_A_plus_B']
  zj=a['B_primary_signed_z']
  if zj is not None:
   c['both_B_designs_measured']+=1;c['B_joint_to_primary_sign_flip']+=int(sign(zj)*sign(z1)<0);c['B_joint_negative_primary_positive']+=int(zj<0<z1);c['B_joint_positive_primary_negative']+=int(z1<0<zj)
  else:c['B_primary_measured_joint_unavailable']+=1
  if gate['repeat_and_morphology_pass']:c['actual_repeat_and_morphology_pass']+=1;c['actual_repeat_and_morphology_pass_B_positive']+=int(z1>0)
 counts.update(c);bygroup[a['tic'],a['pass'],j].update(c);rows.append(row)
assert len(rows)==297
print(json.dumps({'scope':plan['scope'],'input_sha256':H(raw),'unique_B_geometry_model_records':len(out),'unique_B_measured':sum(x['status']=='RETURNED' for x in out.values()),'counts':dict(counts),'by_group':[{'group':k,'counts':dict(v)} for k,v in sorted(bygroup.items())],'max_absolute_errors':dict(zip(['depth','error','signed_z','gain'],errors.tolist())),'max_nested_gain_error':nested_error,'rows':rows,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
