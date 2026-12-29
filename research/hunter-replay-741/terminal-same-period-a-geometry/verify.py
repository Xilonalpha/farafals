"""A-only identical-period comparison: common physical likelihood, no B fit or promotion."""
from pathlib import Path
import ast,hashlib,json,math,struct,sys
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
base=Path(sys.argv[1]);here=Path(__file__).parent
def read(p,sha):
 b=p.read_bytes();assert H(b)==sha,p;return b
read(here/'PLAN.json','c21c79bbc8dbadab71dc1fe74f3d08f5936146a14b6073c771b1283fbae3bbff')
raw=read(here/'A_INPUT.bin','3478abed4959c8bf228fe6a8047565f50e77c89f6d0e230e6484400279b891c9')
meta=json.loads((here/'A_PREPARED.json').read_text());assert meta['input_sha256']==H(raw)
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','factor_ldl','whiten','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(func)==len(names);exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'))
exp=120/86400
assert raw[:4]==b'GBK1' and struct.unpack_from('>i',raw,4)[0]==4;i=8;data={}
for _ in range(4):
 di,n=struct.unpack_from('>ii',raw,i);i+=8;rows=[];gg=[]
 for j in range(n):
  t,y,s,k=struct.unpack_from('>dddi',raw,i);i+=28
  native=np.frombuffer(raw,'>f8',count=k,offset=i).astype(float);i+=8*k;rows.append((t,y,s));gg.append(native)
 data[di]=(*np.array(rows).T,gg)
m,=struct.unpack_from('>i',raw,i);i+=4;assert m==7
clocks=[]
for _ in range(m):
 di,lane,rank,p,e,h=struct.unpack_from('>iiiddd',raw,i);i+=36;clocks.append((di,lane,p,e,h))
assert len(clocks)==7 and i==len(raw)
kt={}
for s in (here/'KOTLIN.tsv').read_text().splitlines():
 di,lane,j,count,*v=s.split('\t');kt[(int(di),int(lane),int(j))]=(int(count),np.array(list(map(float,v))))
assert len(kt)==21
models=[(0,.02),(.0004,.02),(.001,.08)];factors_by={}
for di,(c,y,e,g) in data.items():
 fs=[]
 for amp,tau in models:
  U,V,D,phi=factors(g,c,e,amp,tau);dd,w=factor_ldl(U,V,D,phi);fs.append((U,dd,w,phi))
 factors_by[di]=fs
out=[];errors=np.zeros(4)
for di,lane,p,t,h in clocks:
 c,y,e,g=data[di];T=avg_profile(g,p,t,h/24);assert np.all((T>=0)&(T<=1));count=int((T>0).sum());assert 0<count<len(c)
 X=np.column_stack([np.ones(len(c)),c-c[0],-T,y]);res=[]
 for j,(U,dd,w,phi) in enumerate(factors_by[di]):
  Z=whiten(X,U,dd,w,phi);M=Z[:,:3];Y=Z[:,3];Q,R=np.linalg.qr(M,mode='reduced');beta=np.linalg.solve(R,Q.T@Y);Ri=np.linalg.inv(R);C=Ri@Ri.T
  err=math.sqrt(C[2,2]);z=beta[2]/err;gain=z*z
  baseq,baser=np.linalg.qr(M[:,:2],mode='reduced');basebeta=np.linalg.solve(baser,baseq.T@Y)
  r0=Y-M[:,:2]@basebeta;r1=Y-M@beta;independent_gain=float(r0@r0-r1@r1)
  assert math.isclose(independent_gain,gain,abs_tol=1e-8,rel_tol=1e-9)
  v=np.array([beta[2],err,z,gain]);kc,kv=kt[(di,lane,j)]
  assert kc==count and np.allclose(v,kv,atol=2e-10,rtol=1e-9),(di,lane,j,v,kv);errors=np.maximum(errors,abs(v-kv))
  res.append({'model':j,'depth':float(beta[2]),'error':err,'signed_z':z,'conditional_delta_chi2':gain,'nested_residual_difference':independent_gain,'template_rows':count})
 out.append({'dataset':di,'lane':lane,'clock':[p,t,h],'models':res})
comparisons=[]
for d in meta['datasets']:
 di=d['dataset'];a=next(v for v in out if v['dataset']==di and v['lane']==0);b=a if d['native_exact_geometry_alias'] else next(v for v in out if v['dataset']==di and v['lane']==1)
 comparisons.append(dict(d,comparison=[{'model':j,'standard_signed_z':x['signed_z'],'native_signed_z':y['signed_z'],'standard_Q':x['conditional_delta_chi2'],'native_Q':y['conditional_delta_chi2'],'native_minus_standard_Q':y['conditional_delta_chi2']-x['conditional_delta_chi2']} for j,(x,y) in enumerate(zip(a['models'],b['models'],strict=True))]))
print(json.dumps({'scope':'A_ONLY_FIXED_GEOMETRY_COMMON_PHYSICAL_CONDITIONAL_LIKELIHOOD_NOT_FAP','input_sha256':H(raw),'unique_fits':21,'max_absolute_errors':dict(zip(['depth','error','signed_z','gain'],errors.tolist())),'comparisons':comparisons,'fits':out,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
