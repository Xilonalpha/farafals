"""External batman templates + celerite2 RealTerm (no parameter inference/FAP)."""
import csv,math,numpy as np,batman,celerite2,sys
from pathlib import Path
from celerite2 import GaussianProcess,terms
base=Path(sys.argv[1]);obs=Path(sys.argv[2])
def profile(t,p,t0,d,depth):
 # Use elapsed time to avoid large BJD floating-point offsets.
 k=np.sqrt(depth);par=batman.TransitParams();par.t0=t0;par.per=p;par.rp=k
 par.a=(1+k)/np.sin(np.pi*d/p);par.inc=90.;par.ecc=0.;par.w=90.;par.u=[];par.limb_dark='uniform'
 m=batman.TransitModel(par,t,supersample_factor=11,exp_time=120/86400)
 return (1-m.light_curve(par))/depth
print('tic\tband\tscenario\tprimary_delta_ppm\tsecondary_delta_ppm\tsecondary_error_delta_ppm\teven_delta_ppm\todd_delta_ppm\todd_even_error_delta_ppm\tshifted_depth_delta_ppm\tshifted_error_delta_ppm')
noise=[(0.,.02),(.0004,.02),(.001,.08)]
for r in csv.DictReader(base.open(),delimiter='\t'):
 fn=obs/f"physical-{r['tic']}-{r['band']}.tsv"
 if not fn.exists():continue
 t,y,e=np.loadtxt(obs/f"{r['tic']}-1.tsv").T
 t0=float(r['T0'])-t[0];t=t-t[0];p=float(r['P']);d=float(r['Dhours'])/24;dep=float(r['depthPpm'])/1e6
 g=profile(t,p,t0,d,dep);s=profile(t,p,t0+.5*p,d,dep)
 phase=float((obs/f"shift-{r['tic']}-{r['band']}.tsv").read_text().split('\t')[2])
 shifted=profile(t,p,t0+phase*p,d,dep)
 odd=np.floor((t-t0)/p+.5).astype(np.int64)%2==1
 X=np.column_stack([np.ones(len(t)),t,-g,-s]);Q=np.column_stack([np.ones(len(t)),t,-g*(~odd),-g*odd]);Z=np.column_stack([np.ones(len(t)),t,-g,-shifted])
 for line,(amp,tau) in zip(fn.read_text().splitlines(),noise):
  z=line.split('\t');k=np.array([float(i) for i in z[1:]],dtype=float)
  if amp:
   gp=GaussianProcess(terms.RealTerm(a=amp*amp,c=1/tau),mean=0);gp.compute(t,yerr=e)
   inv=lambda x:gp.apply_inverse(x)
  else:inv=lambda x:x/(e*e)[:,None] if x.ndim==2 else x/(e*e)
  def solve(M):
   norm=M.T@inv(M);coeff=np.linalg.solve(norm,M.T@inv(y));cov=np.linalg.inv(norm);err=np.sqrt(cov[-1,-1]);contrast=np.sqrt(cov[2,2]+cov[3,3]-2*cov[2,3]);return coeff,err,contrast
  c,err,_=solve(X);oe,_,delta=solve(Q);sh,sherr,_=solve(Z);v=np.array([c[2],c[3],err,oe[2],oe[3],delta,sh[3],sherr])
  dif=abs(v-k)*1e6
  print(r['tic'],r['band'],z[0],*dif,sep='\t')
