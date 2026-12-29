"""Exact grouped exposure model and OU average covariance for retained B ranks. Conditional reference models only."""
import ast,hashlib,json,math,sys,zipfile,struct
from pathlib import Path
import numpy as np
from scipy.linalg import cholesky,solve_triangular
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();pr=p/'GROUPED_B_PLAN.json';assert H(pr.read_bytes())=='8f61eb81e991bab74bf2b18cced81da1a7d91efbbb77e2aaa46d30ceaf4f69bf';plan=json.loads(pr.read_text());assert len(plan['ranks'])==27 and not plan['protected_access'];exp=plan['native_exposure_days'];phases=plan['phase_order'];models=plan['models']
# Reuse the previously verified input grouping, exact checksum reader and trapezoid antiderivative.
def get(name,fn,sha):
 raw=(p/name).read_bytes();assert H(raw)==sha;return next(x for x in ast.parse(raw.decode()).body if isinstance(x,ast.FunctionDef) and x.name==fn)
for name,fn,sha in [('audit_sap_depth.py','hdus','0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505'),('upstream_residual_raw.py','grouped','dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d'),('upstream_physical.py','mask','f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c'),('upstream_verify_fixed_b.py','profile','46d6e5b75b6a3e3df2291db935ed0fe75f6657cc6619851e35c3e1e83ebd0d67')]:exec(compile(ast.Module(body=[get(name,fn,sha)],type_ignores=[]),'<pinned function>','exec'))
# Exact linear averaging of OU point covariance at the original 120s cadence centers:
# K_ij = U_i*V_j*exp(-(c_i-c_j)/tau) for i>j; U,V derived from group times.
def factors(groups,centers,errors,amp,tau):
 assert tau>0 and amp>=0 and len(groups)==len(centers)==len(errors) and np.all(errors>0);U=[];V=[];D=[]
 for t,c,s in zip(groups,centers,errors,strict=True):
  assert len(t)>0 and np.all(np.diff(t)>0);x=t-c
  U.append(amp*np.mean(np.exp(-x/tau)));V.append(amp*np.mean(np.exp(x/tau)));D.append(s*s+amp*amp*np.mean(np.exp(-abs(t[:,None]-t[None,:])/tau)))
 assert all(a[-1]<b[0] for a,b in zip(groups,groups[1:]));return np.array(U),np.array(V),np.array(D),np.exp(-np.diff(centers)/tau)
def factor_ldl(U,V,A,phi):
 d=np.empty(len(A));w=np.empty(len(A));state=0.
 for i in range(len(A)):
  d[i]=A[i]-U[i]*U[i]*state;assert np.isfinite(d[i]) and d[i]>0;w[i]=(V[i]-U[i]*state)/d[i]
  if i<len(phi):state=phi[i]**2*(state+d[i]*w[i]**2)
 return d,w
def whiten(X,U,d,w,phi):
 X=np.asarray(X,dtype=float);assert X.ndim==2 and X.shape[0]==len(U);out=np.empty_like(X);state=np.zeros(X.shape[1])
 for i in range(len(U)):
  v=X[i]-U[i]*state;out[i]=v/math.sqrt(d[i]);
  if i<len(phi):state=phi[i]*(state+w[i]*v)
 return out
def dense(U,V,A,c,tau):
 K=np.diag(A.copy())
 for i in range(1,len(A)):
  K[i,:i]=U[i]*V[:i]*np.exp(-(c[i]-c[:i])/tau);K[:i,i]=K[i,:i]
 return K
def direct_cov(groups,err,amp,tau):
 t=np.concatenate(groups);G=np.zeros((len(groups),len(t)));j=0
 for i,x in enumerate(groups):G[i,j:j+len(x)]=1/len(x);j+=len(x)
 return G@(amp*amp*np.exp(-abs(t[:,None]-t[None,:])/tau))@G.T+np.diag(err**2)
def check_cov(groups,c,s,amp,tau,full_direct=False):
 U,V,A,phi=factors(groups,c,s,amp,tau);d,w=factor_ldl(U,V,A,phi);K=dense(U,V,A,c,tau);L=cholesky(K,lower=True,check_finite=True);rng=np.random.default_rng(9981);X=np.column_stack([np.ones(len(c)),c-c[0],rng.normal(size=len(c))]);Y=whiten(X,U,d,w,phi);Y0=solve_triangular(L,X,lower=True);err=float(np.max(abs(Y-Y0)));scale=max(1.,float(np.max(abs(Y0))));assert err<=2e-10*scale;logdet=abs(float(np.log(d).sum()-2*np.log(np.diag(L)).sum()));assert logdet<1e-8
 if full_direct:direct=direct_cov(groups,s,amp,tau);pair_error=float(np.max(abs(direct-K)));assert pair_error<1e-17
 else:
  # Deterministic direct native pair sums across every adjacent group and 97 spaced pairs.
  pairs={(i,i) for i in range(len(c))}|{(i,i-1) for i in range(1,len(c))}|{(i,(i*31+17)%len(c)) for i in range(0,len(c),max(1,len(c)//97))};pair_error=max(abs(float(K[i,j])-(amp*amp*float(np.mean(np.exp(-abs(groups[i][:,None]-groups[j][None,:])/tau)))+(s[i]**2 if i==j else 0))) for i,j in pairs);assert pair_error<1e-17
 return (U,d,w,phi,L),{'rows':len(c),'whiten_max_absolute_error':err,'whiten_relative_to_max':err/scale,'logdet_absolute_error':logdet,'direct_native_cov_pair_max_error':pair_error,'dense_actual_matrix':True}
# Synthetic algebra checks, not observations. Singletons, unequal contiguous groups, and gaps.
syn=[]
for sizes in ([1]*13,[1,3,2,7,1,4,2,6],[9,1,2,1,1,4]):
 t=np.cumsum(np.linspace(.001,.003,sum(sizes)));t[len(t)//2:]+=.19;bounds=np.r_[0,np.cumsum(sizes)];gg=[t[a:b] for a,b in zip(bounds,bounds[1:])];c=np.array([np.mean(g) for g in gg]);s=np.linspace(.00011,.00027,len(c))
 for amp,tau in models:
  _,v=check_cov(gg,c,s,amp,tau,True);syn.append({'group_sizes':sizes,'amp':amp,'tau':tau,**v})
app=p/'exact-app-residual-success.zip';orig=p/'public-terminal-231717326-52347294161.zip';assert H(app.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0' and H(orig.read_bytes())=='cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32';root='terminal-output/231717326/custody/'
with zipfile.ZipFile(app) as z,zipfile.ZipFile(orig) as o:
 r=json.loads(z.read(root+'terminal-receipt.json'));assert H(z.read(root+'terminal-receipt.json'))==plan['source_receipt_sha256'];prod=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B');assert prod['sha256']==plan['B_fits_sha256'];raw=o.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(raw)==prod['sha256'];hh=list(hdus(raw));ph,h=hh[0][0],hh[1][0];assert ph['TICID']==h['TICID']=='231717326' and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5;dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1']);x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,f,s=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'));ok=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0);t,f,s=t[ok],f[ok],s[ok];assert len(t)==prod['rawCadences'];c,y,e=grouped((t,f,s));assert len(c)==prod['retainedCadences'];stride=max(2,math.ceil(len(t)/3600));edges=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,len(t)];gsl=[slice(i,min(i+stride,b)) for a,b in zip(edges,edges[1:]) for i in range(a,b,stride)];mid=np.array([np.add.accumulate(t[g])[-1]/(g.stop-g.start) for g in gsl]);ii=np.searchsorted(mid,c);assert np.array_equal(mid[ii],c);groups=[t[gsl[i]] for i in ii];assert sum(map(len,groups))==len(t);maskrow=next(x['detail'] for x in r['analysisLaneTrace']['lanes'] if x['pass']==1 and x['lane']=='RESIDUAL_CONTINUATION');assert maskrow['maskBasis']=='LOCAL_A_EPHEMERIS';q=maskrow['mask'];m2=mask((c,y,e),q['periodDays'],q['epochBtjd'],q['durationHours']);keep=np.searchsorted(c,m2[0]);assert np.array_equal(c[keep],m2[0]) and len(keep)==maskrow['remainingB'];pdata={1:(c,y,e,groups),2:(*m2,[groups[i] for i in keep])}

def avg_profile(groups,period,epoch,duration):
 lengths=np.array(list(map(len,groups)));starts=np.r_[0,np.cumsum(lengths)[:-1]];v=profile(np.concatenate(groups),period,epoch,duration);return np.add.reduceat(v,starts)/lengths

def fit(X,Y):
 beta,_,rank,_=np.linalg.lstsq(X,Y,rcond=None)
 if rank!=X.shape[1]:return None
 C=np.linalg.inv(X.T@X);err=np.sqrt(np.diag(C));assert np.all(np.isfinite(beta)) and np.all(np.isfinite(C)) and np.all(err>0);return beta,C

def record(f,T,c,q):
 beta,C=f;depth=beta[2:];sd=np.sqrt(np.diag(C)[2:]);z=depth/sd;contr=depth[0]-depth[1:];cs=np.sqrt(C[2,2]+np.diag(C)[3:]-2*C[2,3:]);assert np.all(cs>0);cov=[]
 for i,phase in enumerate(phases):
  pts=T[:,i]>0;cy=np.rint((c[pts]-(q['epochBtjd']+phase*q['periodDays']))/q['periodDays']).astype(np.int64);_,nums=np.unique(cy,return_counts=True);cov.append({'template_rows':int(pts.sum()),'covered_windows_at_least_two_group_centers':int((nums>=2).sum())})
 return {'status':'CONDITIONAL_JOINT_FIT_RETURNED','phase_depth':depth.tolist(),'conditional_error':sd.tolist(),'signed_z':z.tolist(),'primary_minus_control_depth':contr.tolist(),'difference_conditional_error':cs.tolist(),'primary_minus_control_z':(contr/cs).tolist(),'template_coverage':cov,'primary_exceeds_every_control_depth':bool(np.all(contr>0))}
result={'scope':'GROUPED_EXPOSURE_EXACT_AVERAGED_OU_REFERENCE_DIAGNOSTIC_NOT_CALIBRATION','plan_sha256':H(pr.read_bytes()),'source_receipt_sha256':plan['source_receipt_sha256'],'B_fits_sha256':prod['sha256'],'all_three_HDU_checksums_verified':True,'raw_B_accepted_cadences':len(t),'synthetic_algebra_tests':syn,'passes':[],'rows':[],'protected_access':False,'new_photometry_downloads':0,'FAP':None,'calibrationEligible':False}
for pn,(c,y,e,groups) in pdata.items():
 assert len(c)==len(groups);diag=[];data=[]
 for i,(amp,tau) in enumerate(models):
  factor,check=check_cov(groups,c,e,amp,tau);data.append(factor);diag.append({'model':i,'amp':amp,'tau':tau,**check})
 result['passes'].append({'pass':pn,'group_count':len(groups),'native_cadences_in_groups':sum(map(len,groups)),'group_size_histogram':{str(k):sum(len(g)==k for g in groups) for k in set(map(len,groups))},'covariance_checks':diag})
 for q in [q for q in plan['ranks'] if q['pass']==pn]:
  period,epoch,duration=q['periodDays'],q['epochBtjd'],q['durationHours']/24;row={'pass':pn,'lane':q['lane'],'rank':q['rank'],'seal_sha256':q['seal_sha256'],'models':[]}
  if not 0<duration<period/4:row['models']=[{'model':i,'status':'OUTSIDE_ORIGINAL_JOINT_DURATION_DOMAIN'} for i in range(3)];result['rows'].append(row);continue
  T=np.column_stack([avg_profile(groups,period,epoch+phase*period,duration) for phase in phases]);T0=np.column_stack([profile(c,period,epoch+phase*period,duration) for phase in phases]);assert np.all((T>=0)&(T<=1));X=np.column_stack([np.ones(len(c)),c-c[0],-T]);X0=np.column_stack([np.ones(len(c)),c-c[0],-T0]);row['max_profile_difference_group_vs_single_exposure']=float(np.max(abs(T-T0)));gi,pi=np.unravel_index(np.argmax(abs(T-T0)),T.shape);row['max_profile_difference_detail']={'group_index':int(gi),'phase':phases[pi],'native_exposure_count':len(groups[gi]),'native_times_btjd':groups[gi].tolist(),'group_mean_btjd':float(c[gi]),'group_span_minutes':float((groups[gi][-1]-groups[gi][0])*1440),'averaged_profile':float(T[gi,pi]),'single_center_exposure_profile':float(T0[gi,pi])};row['exact_template_rows_by_phase']=[int((T[:,j]>0).sum()) for j in range(5)];row['single_center_template_rows_by_phase']=[int((T0[:,j]>0).sum()) for j in range(5)];row['white_single_exposure_approximation']={'status':'NO_ESTIMABLE_JOINT_FIT'}
  if all((T0[:,j]>0).any() and not (T0[:,j]>0).all() for j in range(5)):
   aa=fit(X0/e[:,None],y/e)
   if aa is not None:row['white_single_exposure_approximation']=record(aa,T0,c,q)
  for i,(U,d,w,phi,L) in enumerate(data):
   if any(not (T[:,j]>0).any() or (T[:,j]>0).all() for j in range(5)):row['models'].append({'model':i,'status':'NO_ESTIMABLE_JOINT_FIT'});continue
   combined=np.column_stack([X,y]);S=whiten(combined,U,d,w,phi);S0=solve_triangular(L,combined,lower=True);a=fit(S[:,:-1],S[:,-1]);b=fit(S0[:,:-1],S0[:,-1]);assert (a is None)==(b is None)
   if a is None:row['models'].append({'model':i,'status':'NO_ESTIMABLE_JOINT_FIT'});continue
   ab,ac=a;bb,bc=b;be=float(np.max(abs(ab-bb)));ce=float(np.max(abs(ac-bc)));assert np.allclose(ab,bb,rtol=1e-8,atol=2e-11) and np.allclose(ac,bc,rtol=1e-8,atol=2e-14);rec=record(a,T,c,q);row['models'].append({'model':i,'dense_coefficient_max_error':be,'dense_covariance_max_error':ce,**rec})
  result['rows'].append(row)
result['rows'].sort(key=lambda x:(x['pass'],x['lane'],x['rank']));assert len(result['rows'])==27;result['finite_fits']=sum(r['status']=='CONDITIONAL_JOINT_FIT_RETURNED' for row in result['rows'] for r in row['models']);result['requested_fits']=81;print(json.dumps(result,sort_keys=True,indent=2,allow_nan=False))
