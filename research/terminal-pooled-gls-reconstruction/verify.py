"""Independent semiseparable LDL covariance + QR for actual pooled/reference phase receipts."""
import ast,collections,hashlib,json,pathlib,struct,math
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();r=json.loads((P/'LOCAL_EXPECTED.json').read_text())
raw=(P/'LOCAL_INPUT.bin').read_bytes();assert H(raw)==r['input_sha256'];pos=0;n,=struct.unpack_from('>i',raw,pos);pos+=4;assert n==2
data={};clocks={}
for _ in range(n):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n=struct.unpack_from('>ci',raw,pos);pos+=5;data[di,side.decode()]=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float).T;pos+=3*n*8
m,=struct.unpack_from('>i',raw,pos);pos+=4;assert m==6
for _ in range(m):
 i,di,p,e,h=struct.unpack_from('>ii3d',raw,pos);pos+=32;clocks[i]=(di,p,e,h);assert [p,e,h]==r['cases'][i]['clock']
assert pos==len(raw)==pos
pin=(R/'audit_grouped_b_covariance.py').read_bytes();assert H(pin)=='f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd'
fs=[n for n in ast.parse(pin).body if isinstance(n,ast.FunctionDef)and n.name in {'factor_ldl','whiten'}];assert len(fs)==2;exec(compile(ast.Module(body=fs,type_ignores=[]),'exact_prior_ldl_whiten','exec'),globals())
exp=120/86400
def profile(t,p,e,d):
 x=(t-e)-np.rint((t-e)/p)*p;outer=d/2;ramp=.15*d;inner=outer-ramp
 def inte(z):
  out=np.zeros_like(z);m=(z>=-outer)&(z<-inner);out[m]=(z[m]+outer)**2/(2*ramp);m=(z>=-inner)&(z<=inner);out[m]=ramp/2+z[m]+inner;m=(z>inner)&(z<outer);out[m]=d-ramp-(outer-z[m])**2/(2*ramp);out[z>=outer]=d-ramp
  return out
 return np.clip((inte(x+exp/2)-inte(x-exp/2))/exp,0,1)
rawkt=(P/'KOTLIN.tsv').read_bytes();assert rawkt==(P/'KOTLIN.verify.tsv').read_bytes();kt={};cnt=collections.Counter();maxerr=collections.defaultdict(float)
def same(k,a,b):
 a=float(a);b=float(b);cnt['scalar_comparisons']+=1
 if struct.pack('>d',a)==struct.pack('>d',b):cnt['exact_binary64']+=1
 else:cnt['not_bit_exact']+=1;assert abs(a-b)<1e-8*max(1,abs(b))
 maxerr[k]=max(maxerr[k],abs(a-b))
for s in rawkt.decode().splitlines():
 i,side,j,model,phase,amp,tau,c,d,e,n=s.split('\t');k=(int(i),side,int(j));assert k not in kt;ex=r['cases'][k[0]]['expected'][side][0]['phaseFits'][k[2]]
 assert model==ex['scenario'];cnt['exact_model_labels']+=1
 for name,val in [('phase',phase),('referenceAmplitudePpm',amp),('referenceCorrelationDays',tau),('conditionalDepthPpm',d),('conditionalErrorPpm',e)]:same(name,val,ex[name])
 assert int(c)==ex['coveredWindows'] and int(n)==ex['usedRows'];cnt['exact_integer_fields']+=2
 kt[k]=(float(d),float(e),int(c))
assert len(kt)==144
phases=[0.,.25,.5,.75];models=[(0.,.02),(.0004,.02),(.001,.08)];indmax=collections.defaultdict(float);comp=[]
for (di,side),(t,y,err)in data.items():
 ids=[i for i,x in clocks.items()if x[0]==di];assert len(ids)==3
 specs=[(i,p,e+phase*p,h,phase)for i in ids for _,p,e,h in [clocks[i]]for phase in phases]
 T=np.column_stack([profile(t,p,e,h/24)for i,p,e,h,phase in specs]);X=np.column_stack([np.ones(len(t)),t-t[0],y,-T])
 cover=[]
 for j,(i,p,e,h,phase)in enumerate(specs):
  pts=T[:,j]>0;cycles=np.rint((t[pts]-e)/p).astype(int);_,ns=np.unique(cycles,return_counts=True);cover.append(int((ns>=2).sum()))
 for u,(amp,tau)in enumerate(models):
  U=np.full(len(t),amp);V=U.copy();D=err**2+amp*amp;phi=np.exp(-np.diff(t)/tau);dd,w=factor_ldl(U,V,D,phi);Z=whiten(X,U,dd,w,phi);Y=Z[:,2]
  for k,(i,p,e,h,phase)in enumerate(specs):
   nuisance=k-k%4+(2 if k%4==0 else 0);M=Z[:,[0,1,3+nuisance,3+k]];Q,rr=np.linalg.qr(M,mode='reduced');assert np.linalg.matrix_rank(M)==4
   beta=np.linalg.solve(rr,Q.T@Y);Ri=np.linalg.inv(rr);C=Ri@Ri.T;dv=float(beta[3]*1e6);ev=float(math.sqrt(C[3,3])*1e6)
   a,b,c=kt[i,side,u*4+k%4];assert c==cover[k],(i,side,u,k,c,cover[k])
   assert abs(dv-a)<1e-6*max(1,abs(a))and abs(ev-b)<1e-6*max(1,abs(b)),(i,side,u,k,dv,a,ev,b)
   indmax['depthPpm']=max(indmax['depthPpm'],abs(dv-a));indmax['errorPpm']=max(indmax['errorPpm'],abs(ev-b));comp.append((i,side,u,k%4))
assert len(set(comp))==144
summary=[]
for i in range(6):
 for side in 'AB':
  p=[{'scenario':u,'phase':phases[j],'signed_conditional_z':kt[i,side,u*4+j][0]/kt[i,side,u*4+j][1]}for u in range(3)for j in range(4)]
  summary.append({'clock':i,'side':side,'primary_signed_z':[p[u*4]['signed_conditional_z']for u in range(3)],'max_control_signed_z':[max(v['signed_conditional_z']for v in p[u*4+1:u*4+4])for u in range(3)]})
out={'scope':'ACTUAL_ARCHIVED_FIXED_A_POOLED_REFERENCE_GLS_NOT_FAP','physical_pairs':2,'distinct_clocks':6,'observed_phase_fits':144,'receipt_occurrences':r['occurrence_counts'],'actual_source_blobs':{'HunterCorrelatedTransitDiagnostic.kt':'ebe1cb567e22129d1debe695eb55c1065b652c61','HunterJointTransitDiagnostic.kt':'4e39771963b7b5e67193feaa27e5cc38840cd3c8'},'same_source_at_three_exact_writer_builds':True,'exact_comparison_counts':dict(cnt),'archive_max_abs_differences':dict(maxerr),'independent_ldl_qr_max_abs_differences_ppm':dict(indmax),'all_144_independent_coverages_and_fits_match':True,'primary_control_conditional_z_descriptive':summary,'local_input_sha256':H(raw),'kotlin_output_sha256':H(rawkt),'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
