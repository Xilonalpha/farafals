import os,sys,pathlib,csv,hashlib,ctypes
import numpy as np
from celerite2 import GaussianProcess,terms,driver,__version__
from astropy.io import fits
assert __version__=='0.3.2'
base=pathlib.Path(os.environ.get("BUILD_DIR", pathlib.Path(__file__).parent))
lib=ctypes.CDLL(str(base/'libcelerite_sho_host.so'))
vp=ctypes.POINTER(ctypes.c_double)
lib.sho_whiten.argtypes=[ctypes.c_int,ctypes.c_int,vp,vp,vp,*([ctypes.c_double]*3),vp,vp];lib.sho_whiten.restype=ctypes.c_int

def native(t,var,rhs,s0,w0,q):
    t,var,rhs=[np.asarray(z,dtype='float64',order='C') for z in [t,var,rhs]]
    out=np.empty_like(rhs); ld=np.zeros(1,dtype='float64')
    ptr=lambda x:x.ctypes.data_as(vp)
    rc=lib.sho_whiten(len(t),rhs.shape[1],ptr(t),ptr(var),ptr(rhs),s0,w0,q,ptr(out),ptr(ld))
    if rc!=0: raise ValueError(f'native status {rc}')
    return out,ld[0]
def design(t,y):
    # fixed numerical test templates (not discovered, not supplied published ephemerides)
    x=t-t[0]; return np.c_[y,np.ones(len(x)),x/max(x[-1],1e-8), -(np.abs((x-.3+1.1)%2.2-1.1)<.06).astype(float), -(np.abs((x-.45+1.7)%3.4-1.7)<.09).astype(float)]
def check(name,t,y,e,params,dense=False):
    x=t-t[0]; rhs=design(t,y); var=e*e
    s0,w0,q=params
    z,ld=native(t,var,rhs,*params)
    gp=GaussianProcess(terms.SHOTerm(S0=s0,w0=w0,Q=q));gp.compute(x,diag=var)
    zr=np.empty_like(rhs)
    driver.solve_lower(gp._t,gp._c,gp._U,gp._W,rhs,zr)
    zr/=np.sqrt(gp._d)[:,None]
    fit=np.linalg.lstsq(z[:,1:],z[:,0],rcond=None)[0]; fit_ref=np.linalg.lstsq(zr[:,1:],zr[:,0],rcond=None)[0]
    ll=-.5*(np.square(z[:,0]-z[:,1:]@fit).sum()+ld+len(x)*np.log(2*np.pi))
    llr=-.5*(np.square(zr[:,0]-zr[:,1:]@fit_ref).sum()+gp._log_det+len(x)*np.log(2*np.pi))
    assert np.allclose(z,zr,rtol=1e-10,atol=2e-8)
    assert np.allclose(ld,gp._log_det,rtol=1e-11,atol=1e-8)
    assert np.allclose(fit,fit_ref,rtol=1e-9,atol=1e-10)
    assert np.isclose(ll,llr,rtol=1e-10,atol=1e-8)
    if dense:
      cov=gp.kernel.get_value(x[:,None]-x[None,:])+np.diag(var)
      chol=np.linalg.cholesky(cov)
      zd=np.linalg.solve(chol,rhs)
      assert np.allclose(z,zd,rtol=1e-10,atol=2e-8)
    return [name,len(x),q,float(np.max(np.abs(z-zr))),abs(ld-gp._log_det),float(np.max(np.abs(fit-fit_ref))),abs(ll-llr)]
rng=np.random.default_rng(864)
rows=[]
for n in [30,200]:
 t=np.cumsum(rng.uniform(.001,.08,n)); e=rng.uniform(.0003,.001,n); y=rng.normal(0,.002,n)
 for q in [.3,.5,1.3,8.0]:
  rows.append(check('SYNTHETIC',t,y,e,(1e-6,2.,q),True))
manifest=pathlib.Path(__file__).parent/'manifest.tsv'
fitsdir=pathlib.Path(os.environ['FITS_DIR'])
for r in csv.DictReader(manifest.open(),delimiter='\t'):
 p=fitsdir/r['fileA']
 if not p.is_file():continue
 assert hashlib.sha256(p.read_bytes()).hexdigest()==r['shaA']
 with fits.open(p,memmap=True) as hd:
  d=hd[1].data; t,y,e,quality=[np.asarray(d[k]) for k in ['TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY']]
 mask=(quality==0)&np.isfinite(t)&np.isfinite(y)&np.isfinite(e)&(y>0)&(e>0)
 t,y,e=[np.asarray(a[mask],dtype='float64') for a in [t,y,e]]
 ix=np.argsort(t); t,y,e=t[ix],y[ix],e[ix];assert np.all(np.diff(t)>0)
 baseline=np.median(y); y=y/baseline-1.;e=e/baseline
 # A fixed covariance law is used for numeric equivalence only: not fitted to B nor accepted as physical.
 for q in [.3,1.3,8.]:
  rows.append(check('A_TIC_'+r['tic'],t,y,e,(1e-6,2.,q)))
 if sum(x[0].startswith('A_') for x in rows)>=9:break
assert sum(x[0].startswith('A_') for x in rows)>=9
writer=csv.writer(sys.stdout,delimiter='\t',lineterminator='\n'); writer.writerow(['data','n','Q','max_abs_whiten_diff','abs_logdet_diff','max_abs_gls_coeff_diff','abs_conditional_ll_diff']);writer.writerows(rows)
# malformed inputs must fail rather than emit nominal evidence
for t,var,p in [(np.array([0.,0.]),np.ones(2),(1.,1.,1.)),(np.array([0.,1.]),np.zeros(2),(1.,1.,1.)),(np.array([0.,1.]),np.ones(2),(1.,1.,-1.))]:
 try:native(t,var,np.ones((2,1)),*p)
 except ValueError:pass
 else:raise AssertionError('malformed input accepted')
print('PASS: all comparisons + 3 fail-closed invalid cases',file=sys.stderr)
