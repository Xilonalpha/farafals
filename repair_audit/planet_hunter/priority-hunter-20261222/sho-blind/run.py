import sys,os,ctypes,csv,hashlib,time,pathlib
import numpy as np
from scipy.optimize import minimize
from astropy.io import fits
from celerite2 import GaussianProcess,terms
from scipy.linalg import qr
base=pathlib.Path('/tmp/sint-sho-blind'); data=pathlib.Path('/tmp/sint-hunter-science/fits')
lib=ctypes.CDLL('/tmp/sint-nuance-native/libcelerite_sho_host.so'); vp=ctypes.POINTER(ctypes.c_double)
lib.sho_whiten.argtypes=[ctypes.c_int,ctypes.c_int,vp,vp,vp,*([ctypes.c_double]*3),vp,vp];lib.sho_whiten.restype=ctypes.c_int

def white(t,var,rhs,params):
 t,var,rhs=[np.asarray(z,dtype='float64',order='C') for z in [t,var,rhs]]; out=np.empty_like(rhs); ld=np.zeros(1)
 rc=lib.sho_whiten(len(t),rhs.shape[1],*[x.ctypes.data_as(vp) for x in [t,var,rhs]],*params,out.ctypes.data_as(vp),ld.ctypes.data_as(vp))
 if rc:raise ValueError(rc)
 return out

def run(r):
 st=time.monotonic(); p=data/r['fileA'];assert hashlib.sha256(p.read_bytes()).hexdigest()==r['shaA']
 with fits.open(p,memmap=True) as hd:
  d=hd[1].data;t,y,e,q=[np.asarray(d[k]) for k in ['TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY']]
 mask=(q==0)&np.isfinite(t)&np.isfinite(y)&np.isfinite(e)&(y>0)&(e>0);t,y,e=[np.asarray(x[mask],dtype='float64') for x in [t,y,e]];ix=np.argsort(t);t,y,e=t[ix],y[ix],e[ix];assert np.all(np.diff(t)>0);epoch=t[0];t=t-epoch;m=np.median(y);y=y/m-1;e=e/m
 scale=max(np.std(y),np.median(e)); med=np.median(e); span=t[-1]; dt=np.median(np.diff(t));
 # fixed A likelihood only; zero mean on median-normalized flux; include white jitter.
 def objective(log):
  amp,w0,Q,jitter=np.exp(log)
  try:
   gp=GaussianProcess(terms.SHOTerm(sigma=amp,w0=w0,Q=Q));gp.compute(t,diag=e*e+jitter*jitter);return -gp.log_likelihood(y)
  except ValueError:return 1e100
 bounds=np.log([[scale/100,scale*10],[2*np.pi/(2*span),2*np.pi/(4*dt)],[0.2,10],[med/100,scale*3]])
 fit=minimize(objective,np.log([scale,2*np.pi/1,.7,med]),method='L-BFGS-B',bounds=bounds,options={'maxiter':100}); assert fit.success, fit.message
 amp,w0,Q,jitter=np.exp(fit.x); params=(amp*amp/(w0*Q),w0,Q); var=e*e+jitter*jitter
 z=white(t,var,np.c_[y,np.ones(len(t)),t/span],params); basis=np.linalg.qr(z[:,1:])[0]; zy=z[:,0]-basis@(basis.T@z[:,0]);
 # all event centres every 10 min, no ephemeris seed. Single-event GLS scores projected against common linear baseline.
 ds=np.array([20,40,80,160,320])/1440.; step=10/1440.; centers=np.arange(0,span+step,step); lo=np.searchsorted(t,centers[:,None]-ds/2); hi=np.searchsorted(t,centers[:,None]+ds/2); cad=np.arange(len(t)); alln=[]; finalists=[]; fgrid=np.linspace(1/float(r['maximum']),1/float(r['minimum']),int(r['gridPoints']))
 for j,dur in enumerate(ds):
  num=np.zeros(len(centers));den=np.zeros(len(centers)); valid=(hi[:,j]-lo[:,j])>=max(2,int(dur/dt/2))
  for s in range(0,len(centers),128):
   k=np.arange(s,min(s+128,len(centers))); v=-( (cad[:,None]>=lo[k,j])&(cad[:,None]<hi[k,j]) ).astype(float); w=white(t,var,v,params); w=w-basis@(basis.T@w);num[k]=zy@w;den[k]=np.sum(w*w,axis=0)
  valid &= den>0; num[~valid]=0;den[~valid]=0; alln.append(int(valid.sum()))
  # approx fold independent-event sufficient statistics. Every period and phase, nearest event centre. Approx rank only; exact GLS reevaluation below.
  for fr in fgrid:
   period=1/fr; phases=np.arange(0,period,step); times=phases[:,None]+np.arange(int(span/period)+1)[None,:]*period; idx=np.rint(times/step).astype(int); ok=idx<len(centers); idx=np.minimum(idx,len(centers)-1); ns=np.sum(np.where(ok,num[idx],0),axis=1); de=np.sum(np.where(ok,den[idx],0),axis=1); ne=np.sum(ok & (den[idx]>0),axis=1); score=np.where((de>0)&(ns>0)&(ne>=2),.5*ns*ns/np.maximum(de,1e-300),-np.inf); k=np.argmax(score)
   finalists.append((float(score[k]),period,float(phases[k]),dur))
 # exact whitened periodic template GLS review of top 128 approximate scores, including cross-event covariance; same A data only
 top=sorted(finalists,reverse=True)[:128];v=np.column_stack([- (np.abs((t-ph+period/2)%period-period/2)<dur/2).astype(float) for _,period,ph,dur in top]);w=white(t,var,v,params);w=w-basis@(basis.T@w);n=zy@w;d=np.sum(w*w,axis=0);score=np.where((d>0)&(n>0),.5*n*n/np.maximum(d,1e-300),-np.inf);k=np.argmax(score);_,period,phase,dur=top[k]; depth=n[k]/d[k];err=d[k]**-.5
 return [r['tic'],'SHO_EVENT_GLS',period,epoch+phase,dur,depth,err,score[k],depth/err,len(t),*params,jitter,fit.fun,sum(alln),len(fgrid),time.monotonic()-st]
if __name__=='__main__':
 manifest=list(csv.DictReader(open('/tmp/sint-hunter-science/wotan-blind/manifest.tsv'),delimiter='\t'))
 targets={'229400092','424435940','63122176','164884235','171971636','178352046','294197236'}
 writer=csv.writer(sys.stdout,delimiter='\t',lineterminator='\n');writer.writerow(['tic','method','period','epoch','duration_days','depth','error','likelihood','snr','n','S0','w0','Q','jitter','A_nll','event_fits','frequency_grid','seconds']);sys.stdout.flush()
 for r in manifest:
  if r['tic'] not in targets:continue
  # explicitly strip reference period/name/class/ B metadata before passing to search
  row={k:r[k] for k in ['tic','fileA','shaA','minimum','maximum','gridPoints']}
  try:writer.writerow(run(row));sys.stdout.flush()
  except Exception as e: print(r['tic'],repr(e),file=sys.stderr,flush=True)
