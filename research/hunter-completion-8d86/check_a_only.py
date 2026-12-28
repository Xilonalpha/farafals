"""Independent GLS least squares on the exact A input; B only fixed prediction.
Not a change to the threshold, not calibrated; developmental posthoc case."""
import numpy as np, pathlib,json,struct,hashlib,sys,math
if not __debug__: raise RuntimeError("Assertions required")
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parent.parent/"hunter-replay-741"))
from physical import sector
D=pathlib.Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();raw=(D/'PLAN.json').read_bytes();assert H(raw)=='0761cb3598ecc1aaf337d477e376fde579d9bfd4b988b4162b0afbd8e20bee3c';plan=json.loads(raw);assert plan['no_B_fit'] and not plan['calibrationEligible']
def read(n):
 b=(D/(n+'.bin')).read_bytes();assert H(b)==plan['data'][n]['sha256'];count=struct.unpack('>i',b[:4])[0];a=np.frombuffer(b,dtype='>f8',offset=4).reshape(count,3).astype(float);assert count==plan['data'][n]['rows'];return a.T
A=read('A');B=read('B');p=plan['primary'];nuisance=plan['nuisance'];models=plan['models'];exp=120/86400
# Independent trapezoid integral via integrated positive-part ramps.
def profile(t,box):
 P,E,d=box;x=(t-E)-np.rint((t-E)/P)*P;left=x-exp/2;right=x+exp/2;r=.15*d;outer=d/2;inner=outer-r
 def inte(z):
  # Piecewise clipped primitive avoids catastrophic subtraction far outside.
  out=np.zeros_like(z);m=(z>=-outer)&(z<-inner);out[m]=(z[m]+outer)**2/(2*r);m=(z>=-inner)&(z<=inner);out[m]=r/2+z[m]+inner;m=(z>inner)&(z<outer);out[m]=d-r-(outer-z[m])**2/(2*r);out[z>=outer]=d-r;return out
 return np.clip((inte(right)-inte(left))/exp,0,1)
def fit(a,second,noise):
 t,y,s=a; X=np.column_stack((np.ones(len(t)),t-t[0],-profile(t,p),-profile(t,second),y));amp,tau=noise;var=amp**2;state=np.zeros(5);Z=np.empty_like(X)
 for i in range(len(t)):
  if i:
   decay=math.exp(-(t[i]-t[i-1])/tau);state*=decay;var=decay**2*var+amp**2*(-math.expm1(-2*(t[i]-t[i-1])/tau))
  total=var+s[i]**2;diff=X[i]-state;Z[i]=diff/math.sqrt(total);state+=var/total*diff;var*=s[i]**2/total
 beta,*_=np.linalg.lstsq(Z[:,:4],Z[:,4],rcond=None);cov=np.linalg.inv(Z[:,:4].T@Z[:,:4]);return beta,np.sqrt(np.diag(cov))
K=json.loads((D/'fit-A.json').read_text());assert len(K)==6;raw=(D/'profile-B.bin').read_bytes();n=struct.unpack('>i',raw[:4])[0];profiles=np.frombuffer(raw,dtype='>f8',offset=4).reshape(n,2);assert n==len(B[0]);
for j,x in enumerate(nuisance):assert np.allclose(profiles[:,j],profile(B[0],x['template']),atol=2e-10,rtol=0)
# Existing fixed-B criterion, unchanged. No promotion or corrected score entered into worker.
box=dict(periodDays=p[0],epochBtjd=p[1],durationHours=p[2]*24,depthPpm=3132.360857521215);phases=[0,.25,.5,.75];orig=[sector(B,box,f) for f in phases];assert orig==[(7,7),(8,0),(6,0),(8,1)];out=[]
for j,x in enumerate(nuisance):
 for m,noise in enumerate(models):
  k=K[j*3+m];assert k['tce']==x['tce'] and k['model']==m and k['rows']==len(A[0]);beta,errs=fit(A,x['template'],noise);v=np.array([k['intercept'],k['slopePerDay'],k['primaryDepth'],k['secondaryDepth']]);e=np.array([k['primaryConditionalError'],k['secondaryConditionalError']]);assert np.allclose(v,beta,atol=1e-12,rtol=2e-8),(v,beta);assert np.allclose(e,errs[2:],atol=1e-12,rtol=2e-8),(e,errs)
  cases=[]
  for offset in plan['model_variations']:
   depth=k['secondaryDepth']+offset*k['secondaryConditionalError'];adj=(B[0],B[1]+depth*profiles[:,j],B[2]);counts=[sector(adj,box,f) for f in phases];cases.append(dict(amplitude_offset_in_conditional_sigma=offset,nuisance_depth_ppm=depth*1e6,phase_counts=counts))
  out.append(dict(tce=x['tce'],noise=noise,A_primary_depth_ppm=k['primaryDepth']*1e6,A_nuisance_depth_ppm=k['secondaryDepth']*1e6,A_nuisance_conditional_sigma_ppm=k['secondaryConditionalError']*1e6,max_parameter_abs_error=float(np.max(abs(v-beta))),max_error_abs_error=float(np.max(abs(e-errs[2:]))),B_predictions=cases))
print(json.dumps(dict(scope=plan['scope'],plan_sha256=H((D/'PLAN.json').read_bytes()),A_rows=len(A[0]),B_rows=len(B[0]),original_B_counts=orig,phase_order=phases,model_fit_and_fixed_B_predictions=out,production_decision='B_CONTROL_ALERT_UNCHANGED',FAP=None,calibrationEligible=False),indent=2,allow_nan=False))
