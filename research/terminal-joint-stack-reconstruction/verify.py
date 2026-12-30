"""Independent actual A-only covariance and B fixed-clock GLS/cycle verification."""
import ast,collections,hashlib,json,pathlib,struct,math
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();r=json.loads((P/'LOCAL_EXPECTED.json').read_text())
raw=(R/'terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)==r['pooled_input_sha256'];pos=0;n,=struct.unpack_from('>i',raw,pos);pos+=4;assert n==2;data={}
for _ in range(n):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n=struct.unpack_from('>ci',raw,pos);pos+=5;data[di,side.decode()]=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float).T;pos+=3*n*8
pin=(R/'audit_grouped_b_covariance.py').read_bytes();assert H(pin)=='f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd'
fs=[n for n in ast.parse(pin).body if isinstance(n,ast.FunctionDef)and n.name in {'factor_ldl','whiten'}];assert len(fs)==2;exec(compile(ast.Module(body=fs,type_ignores=[]),'exact_prior_ldl_whiten','exec'),globals())
exp=120/86400
def profile(t,p,e,d):
 x=(t-e)-np.rint((t-e)/p)*p;outer=d/2;ramp=.15*d;inner=outer-ramp
 def inte(z):
  out=np.zeros_like(z);m=(z>=-outer)&(z<-inner);out[m]=(z[m]+outer)**2/(2*ramp);m=(z>=-inner)&(z<=inner);out[m]=ramp/2+z[m]+inner;m=(z>inner)&(z<outer);out[m]=d-ramp-(outer-z[m])**2/(2*ramp);out[z>=outer]=d-ramp
  return out
 return np.clip((inte(x+exp/2)-inte(x-exp/2))/exp,0,1)
def factor(t,err,amp,tau,jitter):
 U=np.full(len(t),amp);D=err**2+jitter*jitter+amp*amp;phi=np.exp(-np.diff(t)/tau);dd,w=factor_ldl(U,U,D,phi);return U,dd,w,phi
def qr_fit(M,y):
 Q,R=np.linalg.qr(M,mode='reduced');assert np.linalg.matrix_rank(M)==M.shape[1];beta=np.linalg.solve(R,Q.T@y);Ri=np.linalg.inv(R);C=Ri@Ri.T;return beta,C
def likelihood(rows,p,e,h,amp,tau,jitter):
 t,y,err=rows;mask=np.abs((t-e)-np.rint((t-e)/p)*p)>(h/24+exp)/2
 t,y,err=t[mask],y[mask],err[mask];X=np.column_stack([np.ones(len(t)),(t-t[0])/(t[-1]-t[0]),y-y[0]]);fac=factor(t,err,amp,tau,jitter);Z=whiten(X,*fac);beta,C=qr_fit(Z[:,:2],Z[:,2]);res=Z[:,2]-Z[:,:2]@beta
 return float(-.5*(res@res+np.log(fac[1]).sum()+len(t)*np.log(2*np.pi))),len(t)
rawkt=(P/'KOTLIN.jsonl').read_bytes();assert rawkt==(P/'KOTLIN.verify.jsonl').read_bytes();got=[json.loads(l)for l in rawkt.splitlines()];assert len(got)==len(r['cases'])==5
counts=collections.Counter();errors=collections.defaultdict(float);summary=[]
def exact(a,b,path=''):
 if isinstance(a,dict):
  assert isinstance(b,dict)and set(a)==set(b),path
  for k in a:exact(a[k],b[k],path+'/'+k)
 elif isinstance(a,list):
  assert isinstance(b,list)and len(a)==len(b),path
  for i,(v,w)in enumerate(zip(a,b)):exact(v,w,path+'/'+str(i))
 elif isinstance(a,bool)or a is None or isinstance(a,str):
  assert a==b,(path,a,b);counts['exact_boolean_text_null']+=1
 elif isinstance(a,int):
  assert a==b,(path,a,b);counts['exact_integer']+=1
 else:
  assert struct.pack('>d',a)==struct.pack('>d',b),(path,a,b);counts['exact_binary64']+=1
def near(name,a,b,tol=2e-8,atol=2e-8):
 assert a is not None and b is not None,(name,a,b);diff=abs(a-b);errors[name]=max(errors[name],diff)
 assert math.isclose(a,b,abs_tol=atol,rel_tol=tol),(name,a,b,diff)
for c,o in zip(r['cases'],got,strict=True):
 assert c['clock_index']==o['clock_index'];ex=c['expected'];exact(ex,o['stack'])
 outer=c['estimated_outer']
 if outer:
  for f in ('A_profileLogLikelihood','A_whiteProfileLogLikelihood','A_outOfTransitRows','trials','whiteComparatorJitterPpm','amplitudeUpper','jitterUpper','tauLowerDays','tauUpperDays'):exact(outer[f],o[f],f);counts['archived_outer_fields']+=1
  assert len(outer['B_ll'])==1;exact(outer['B_ll'][0]['B_profileLogLikelihood_A_covariance'],o['B_covarianceLogLikelihood']);exact(outer['B_ll'][0]['B_profileLogLikelihood_A_white'],o['B_whiteLogLikelihood']);counts['archived_outer_fields']+=2
 p,e,h=c['clock'];di=c['dataset'];amp=ex['A_noiseAmplitudePpm']/1e6;tau=ex['A_noiseCorrelationDays'];jit=ex['A_noiseJitterPpm']/1e6;wj=o['whiteComparatorJitterPpm']/1e6
 for side in 'AB':
  ll,n=likelihood(data[di,side],p,e,h,amp,tau,jit);white,_=likelihood(data[di,side],p,e,h,0.,tau,wj)
  expected=o['A_profileLogLikelihood']if side=='A'else o['B_covarianceLogLikelihood'];expectedw=o['A_whiteProfileLogLikelihood']if side=='A'else o['B_whiteLogLikelihood']
  near('profile_loglike_abs',ll,expected,atol=2e-6);near('white_profile_loglike_abs',white,expectedw,atol=2e-6)
  if side=='A':assert n==o['A_outOfTransitRows']
 t,y,err=data[di,'B'];phases=[0.,.125,.25,.5,.75];T=np.column_stack([profile(t,p,e+phase*p,h/24)for phase in phases]);X=np.column_stack([np.ones(len(t)),t-t[0],-T,y]);fac=factor(t,err,amp,tau,jit);Z=whiten(X,*fac);M=Z[:,:7];Y=Z[:,7];beta,C=qr_fit(M,Y)
 f=ex['B_sectors'][0]['fit'];assert f['rows']==len(t)
 for k,phase in enumerate(phases):
  q=f['phases'][k];assert q['phase']==phase;pts=T[:,k]>0;assert q['templateRows']==int(pts.sum());cycles=np.rint((t[pts]-(e+phase*p))/p).astype(int);_,ns=np.unique(cycles,return_counts=True);assert q['coveredWindows']==int((ns>=2).sum())
  near('B_depth_ppm',beta[k+2]*1e6,q['signedDepthPpm']);near('B_error_ppm',math.sqrt(C[k+2,k+2])*1e6,q['conditionalErrorPpm'])
  if k:
   near('B_contrast_ppm',(beta[2]-beta[k+2])*1e6,q['primaryMinusControlPpm']);near('B_contrast_error_ppm',math.sqrt(C[2,2]+C[k+2,k+2]-2*C[2,k+2])*1e6,q['differenceConditionalErrorPpm'])
  else:assert q['primaryMinusControlPpm'] is None and q['differenceConditionalErrorPpm']is None
  counts['independent_phase_fits']+=1
 cyc=f['cycleConsistency'];info=1/C[2,2];norm=math.sqrt(info);w=C[:,2]/C[2,2];res=Y-M@beta;G=M.T@M;rhs=M.T@Y;cycles=np.rint((t-e)/p).astype(np.int64)
 near('primary_information',info,cyc['primaryInformation']);near('primary_score',beta[2]*norm,cyc['conditionalPrimaryScore'])
 sums=[];rel=[];countzero=0
 for q in cyc['cycles']:
  k=q['cycle'];mask=cycles==k;assert int(mask.sum())==q['rows'] and int((mask&(T[:,0]>0)).sum())==q['primaryTemplateRows']
  m=M[mask];yy=Y[mask];g=m@w;I=float(g@g);nw=m.T@g;cost=float(nw@C@nw);Rj=float(g@res[mask]);std=math.sqrt(max(0,I-cost))/norm
  expected=I*beta[2]/norm;observed=expected+Rj/norm;sums.append(observed);rel.append(I/info)
  near('cycle_info_fraction',I/info,q['informationFraction']);near('cycle_expected_score',expected,q['expectedScore']);near('cycle_observed_score',observed,q['observedScore']);near('cycle_residual',Rj/norm,q['consistencyResidual'])
  if q['conditionalResidualError']is not None:near('cycle_error',std,q['conditionalResidualError'])
  else:assert std<1e-8
  if q['leaveOneInnovationBlockDepthPpm']is not None:
   g0=G-m.T@m;rhs0=rhs-m.T@yy;reduced=np.linalg.solve(g0,rhs0);inv=np.linalg.inv(g0)
   near('leave_one_depth_ppm',reduced[2]*1e6,q['leaveOneInnovationBlockDepthPpm'],tol=1e-6)
   near('leave_one_error_ppm',math.sqrt(inv[2,2])*1e6,q['leaveOneInnovationBlockConditionalErrorPpm'],tol=1e-6)
  if q['primaryTemplateRows']==0:countzero+=1
  counts['independent_cycle_blocks']+=1
 near('sum_observed_score',sum(sums),cyc['sumObservedScore']);near('sum_info_fraction',sum(rel),1.)
 summary.append({'clock_index':c['clock_index'],'A_out_of_transit_rows':o['A_outOfTransitRows'],'A_noise_search_trials':o['trials'],'A_noise_amplitude_ppm':ex['A_noiseAmplitudePpm'],'A_noise_jitter_ppm':ex['A_noiseJitterPpm'],'A_noise_tau_days':tau,'A_noise_boundary':ex['A_covarianceFitAtBoundary'],'A_loglike_gain_vs_white':o['A_profileLogLikelihood']-o['A_whiteProfileLogLikelihood'],'B_loglike_gain_at_A_fixed_covariance_vs_white':o['B_covarianceLogLikelihood']-o['B_whiteLogLikelihood'],'B_primary_conditional_score':cyc['conditionalPrimaryScore'],'B_cycle_count':len(cyc['cycles']),'B_cycles_without_primary_template_rows':countzero})
out={'scope':'ACTUAL_RECONSTRUCTED_A_ONLY_NOISE_AND_B_JOINT_STACK_NOT_FAP','physical_pairs':2,'distinct_A_clocks':5,'receipt_occurrences':r['occurrence_counts'],'exact_Kotlin_comparisons':dict(counts),'independent_max_absolute_differences':dict(errors),'actual_source_blobs':{'HunterNoiseEstimator.kt':'0fd24cf079268c61ab89c79f431e2f6b68e8966b','HunterHeldoutStack.kt':'c27f9d87bbe974d41f85700dba04ccbbaef4ee00','HunterCorrelatedTransitDiagnostic.kt':'ebe1cb567e22129d1debe695eb55c1065b652c61','HunterJointTransitDiagnostic.kt':'4e39771963b7b5e67193feaa27e5cc38840cd3c8'},'same_source_at_three_exact_writer_builds':True,'compiled_actual_Kotlin_with_JSON_value_sink_not_Android_JSON_runtime':True,'conditional_selected_model_not_noise_law_validation':True,'A_optimizer_complete_trial_surface_not_archived':True,'cases':summary,'kotlin_output_sha256':H(rawkt),'input_sha256':H(raw),'clocks_sha256':r['clocks_sha256'],'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
