"""Partial identifiable contrasts, not a complete-family score; original grouped B only."""
from pathlib import Path
import ast,hashlib,json,math,struct,sys
import numpy as np
from scipy.linalg import cholesky,solve_triangular
H=lambda b:hashlib.sha256(b).hexdigest()
base=Path(sys.argv[1]);here=Path(__file__).parent
def read(p,sha):
 b=p.read_bytes();assert H(b)==sha,p;return b
read(here/'PLAN.json','ca30d28bbbcfea28e7cd04ceca9a9daea5329f42fc6774938b4064419ec5c137')
raw=read(base/'GROUPED_KOTLIN_INPUT.bin','56580995c5f81b098c293cb0741110737ee7df25e40b0a19f1eb37d1c78231f1')
prior=json.loads(read(base/'GROUPED_B_RESULT.json','57c8d0c2c00c3dee5ed0ad0d3a91443b05215b09303cc34ed7d1782e292b1642'))
direct=json.loads(read(base/'GROUPED_DIRECT_RESULT.json','5164a1e64ac550c94ee5fee62ffa8a22d60ba26d2c9aff4b91cee96f91d16a85'))
for name,sha,names in [('audit_grouped_b_covariance.py','f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd',{'factors','dense','avg_profile'}),('upstream_verify_fixed_b.py','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67',{'profile'})]:
 b=read(base/name,sha);func=[x for x in ast.parse(b).body if isinstance(x,ast.FunctionDef) and x.name in names];assert len(func)==len(names)
 exec(compile(ast.Module(body=func,type_ignores=[]),name,'exec'),globals())
exp=120/86400
assert raw[:4]==b'GBK1' and struct.unpack_from('>i',raw,4)[0]==2
i=8;data={}
for _ in range(2):
 pn,n=struct.unpack_from('>ii',raw,i);i+=8;rows=[];gg=[]
 for j in range(n):
  t,y,s,k=struct.unpack_from('>dddi',raw,i);i+=28
  native=np.frombuffer(raw,'>f8',count=k,offset=i).astype(float);i+=8*k;rows.append((t,y,s));gg.append(native)
 data[pn]=(*np.array(rows).T,gg)
m,=struct.unpack_from('>i',raw,i);i+=4;assert m==27
clocks=[]
for _ in range(m):
 pn,lane,rank,p,e,h=struct.unpack_from('>iiiddd',raw,i);i+=36
 if pn==2 and lane==0 and 1<=rank<=4:clocks.append((rank,p,e,h))
assert len(clocks)==4 and i==len(raw)
kt={}
for line in (here/'KOTLIN.tsv').read_text().splitlines():
 rank,model,status,counts,before,vals,missing=line.split('\t');assert status=='PARTIAL_ESTIMABLE_EXACT_ZERO_COLUMN' and missing=='MISSING_QUARTER_PHASE_AND_CONTRAST_NULL'
 kt[(int(rank),int(model))]=(list(map(int,counts.split(','))),list(map(int,before.split(','))),np.array(list(map(float,vals.split(',')))))
assert len(kt)==12;c,y,e,groups=data[2];before_c,_,_,before_groups=data[1]
phases=[0,.125,.25,.5,.75];active=[0,1,3,4];models=[(0,.02),(.0004,.02),(.001,.08)]
# Independently assembled dense covariance, unchanged model.
LL=[]
for amp,tau in models:
 U,V,D,phi=factors(groups,c,e,amp,tau);LL.append(cholesky(dense(U,V,D,c,tau),lower=True,check_finite=True))
rows=[];max_error=0.
for rank,p,t,h in clocks:
 old=next(r for r in prior['rows'] if r['pass']==2 and r['lane']=='NATIVE' and r['rank']==rank)
 assert all(r['status']=='NO_ESTIMABLE_JOINT_FIT' for r in old['models'])
 T=np.column_stack([avg_profile(groups,p,t+ph*p,h/24) for ph in phases])
 B=np.column_stack([avg_profile(before_groups,p,t+ph*p,h/24) for ph in phases])
 counts=(T>0).sum(axis=0).tolist();bc=(B>0).sum(axis=0).tolist()
 assert bc[2]==0 and counts==old['exact_template_rows_by_phase'] and counts[2]==0 and np.all(T[:,2]==0) and all(0<counts[j]<len(c) for j in active)
 X=np.column_stack([np.ones(len(c)),c-c[0],-T]);assert np.array_equal(X[:,4],np.zeros(len(c)))
 # The likelihood is invariant to the unobserved coefficient, and contrast with it is not estimable.
 reduced=X[:,[0,1,2,3,5,6]]
 for model,L in enumerate(LL):
  Z=solve_triangular(L,X,lower=True);Y=solve_triangular(L,y,lower=True);u,sv,vh=np.linalg.svd(Z,full_matrices=False)
  assert int(np.sum(sv>np.finfo(float).eps*sv[0]*max(Z.shape)))==6
  assert np.max(np.abs(np.delete(vh[-1],4)))<1e-10 and abs(abs(vh[-1,4])-1)<1e-10
  assert np.array_equal(Z[:,4],np.zeros(len(c)))
  Zr=Z[:,[0,1,2,3,5,6]];Q,R=np.linalg.qr(Zr,mode='reduced');beta=np.linalg.solve(R,Q.T@Y);Ri=np.linalg.inv(R);C=Ri@Ri.T
  depth=beta[2:];sd=np.sqrt(np.diag(C)[2:]);diff=depth[0]-depth[1:];cs=np.sqrt(C[2,2]+np.diag(C)[3:]-2*C[2,3:])
  v=np.r_[depth,sd,diff,cs]
  kc,kb,kv=kt[(rank,model)];assert kc==counts and kb==bc and np.allclose(v,kv,atol=2e-11,rtol=1e-8),(rank,model,v,kv)
  max_error=max(max_error,float(np.max(abs(v-kv))))
  def expand(vals,inds):
   result=[None]*5
   for j,x in zip(inds,vals,strict=True):result[j]=float(x)
   return result
  rows.append({'rank':rank,'model':model,'clock':[p,t,h],'pre_mask_template_rows':bc,'post_mask_template_rows':counts,
   'design_rank':6,'nullspace_exact_column':4,'conditional_depth':expand(depth,active),'conditional_error':expand(sd,active),
   'signed_z':expand(depth/sd,active),'primary_minus_control_depth':expand(diff,[1,3,4]),'contrast_error':expand(cs,[1,3,4]),'contrast_z':expand(diff/cs,[1,3,4]),
   'complete_five_phase_fit':None,'calibration_eligible':False})
assert len(rows)==12
alias=next(x for x in direct['rows'] if x['pass']==2 and 'alias' in x) if any(x['pass']==2 and 'alias' in x for x in direct['rows']) else None
# The older direct fit can be the pass 2 alias, preserve the original definition.
aliases=[{'pass':r['pass'],'alias':r.get('alias')} for r in direct['rows'] if r.get('alias')]
assert len(aliases)==1 and aliases[0]['pass']==2 and aliases[0]['alias']['rank']==1
print(json.dumps({'scope':'PARTIAL_FIXED_A_CONTRASTS_EXACT_ZERO_COLUMN_NOT_FAP','input_sha256':H(raw),'unique_clocks':4,'fits':12,
 'available_parameter_pairs':48,'available_contrast_pairs':36,'missing_phase_coefficients':12,'missing_contrast_pairs':12,
 'full_joint_status':'UNRESOLVED_MISSING_QUARTER_PHASE','original_direct_alias':aliases,'max_kotlin_python_absolute_error':max_error,'rows':rows,
 'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
