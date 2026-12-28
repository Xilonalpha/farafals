"""Model-conditional innovations and independent heldout prediction diagnostic.
No astronomical null law or Hunter FAP is claimed."""
import ctypes as C, hashlib, json, math, sys
from pathlib import Path
import numpy as np
from scipy.optimize import minimize
from scipy.special import ndtr
if not __debug__: raise RuntimeError("Assertions required")
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
plan=here/'OU_NULL_FEASIBILITY_PLAN.json'
assert H(plan.read_bytes())=='4a45dd29327c5c6f990bfc7fb372fbdd9cb6382e3263d5056389627779a90904'
lib=C.CDLL(str(here/'ou_innovation_transform.so'))
V=np.ctypeslib.ndpointer(dtype=np.float64,ndim=1,flags='C_CONTIGUOUS')
fun=lib.transform
fun.argtypes=[C.c_size_t,V,V,V,C.c_double,C.c_double,C.c_double,C.c_int,V,V,C.POINTER(C.c_double)]
fun.restype=C.c_int
def trans(t,s,x,pars,inverse=False):
    arr=lambda a:np.ascontiguousarray(a,dtype=np.float64)
    t,s,x=map(arr,(t,s,x));n=len(t)
    assert n==len(s)==len(x)>0
    z=np.empty(n);v=np.empty(n);ld=C.c_double()
    assert fun(n,t,s,x,*map(float,pars),int(inverse),z,v,C.byref(ld))==1
    assert np.isfinite(z).all() and (v>0).all() and np.isfinite(ld.value)
    return z,v,ld.value

def algebra_test():
    t=np.array([0,.0013,.0036,.02,.025,.5,.6,1.3])
    s=np.array([.0001,.00012,.00007,.00013,.000085,.0002,.000095,.0001])
    y=np.array([.0003,-.0002,.0001,.0004,-.0002,.0001,.0002,-.0001])
    result=[]
    for pars in [(0,.02,0),(.0004,.02,.00004),(.001,.08,.00008)]:
        amp,tau,jitter=pars
        K=amp**2*np.exp(-abs(t[:,None]-t[None,:])/tau)+np.diag(s*s+jitter*jitter)
        L=np.linalg.cholesky(K)
        z,v,ld=trans(t,s,y,pars);rec,_,_=trans(t,s,z,pars,True)
        dense=np.linalg.solve(L,y)
        zz=np.linspace(-2,2,len(t));imp,_,_=trans(t,s,zz,pars,True)
        err=[float(np.max(abs(z-dense))),float(np.max(abs(rec-y))),float(np.max(abs(imp-L@zz))),abs(ld-2*np.log(np.diag(L)).sum())]
        assert max(err)<1e-10
        result.append(dict(parameters=pars,max_errors=err))
    return dict(scope='SYNTHETIC_LINEAR_ALGEBRA_ONLY',cases=result)

def analyze_data(root,repodir):
    sys.path.insert(0,str(repodir.resolve()))
    import audit_pairs
    assert H(Path(audit_pairs.__file__).read_bytes())=='4bc38fbee8652c57f52cf3e84f564b9ebd1a68901af4dcf1da5d3bc3328aa661'
    raw=(root/'terminal-receipt.json').read_bytes()
    assert H(raw)=='fdb7de7c6a46cfddf2bc3a70a2cf9c6b4415ac068ef7006738d6375ddbb7a56f'
    r=json.loads(raw);assert r['tic']==15363900
    for p in r['verifiedProducts']:
        sector=p['sector'];sha=p['sha256']
        obs,_=audit_pairs.fits(['15363900',str(sector),sha,str(root/'fits'/(sha+'.fits'))])
        t,f,s=obs
        cuts=np.flatnonzero(np.diff(t)>.25)+1
        assert len(cuts)==1 and len(t)==p['retainedCadences']
        n=int(cuts[0]);m=float(np.median(f[:n]));assert m>0
        yield sector,sha,n,t,f/m-1,s/m,m
def profile(t,s,y,pars):
    z,v,ld=trans(t,s,y,pars);u,_,_=trans(t,s,np.ones_like(y),pars)
    mean=float(np.dot(z,u)/np.dot(u,u))
    z=z-mean*u
    nll=float(.5*(np.dot(z,z)+ld+len(t)*math.log(2*math.pi)))
    return nll,mean
def train(t,s,y,kind):
    lo,hi=np.log([1e-8,.25])
    med=float(np.median(s));scale=max(1e-8,float(np.median(abs(y-np.median(y)))*1.4826))
    taulo, tauhi=120/86400,t[-1]-t[0]
    def clamp(v,b):return float(np.clip(v,*b))
    if kind=='white':
        bounds=[(lo,hi)]
        map_pars=lambda q:(0.,.02,float(np.exp(q[0])))
        starts=[[clamp(np.log(v),bounds[0])] for v in (1e-8,med,scale)]
    else:
        bounds=[(lo,hi),(math.log(taulo),math.log(tauhi)),(lo,hi)]
        map_pars=lambda q:tuple(map(float,np.exp(q)))
        starts=[[clamp(math.log(a),bounds[0]),clamp(math.log(tau),bounds[1]),clamp(math.log(j),bounds[2])]
                for a,tau,j in [(scale,.02,med),(med,.08,scale),(scale,.5,1e-8)]]
    allruns=[]
    for start in starts:
        r=minimize(lambda q:profile(t,s,y,map_pars(q))[0],start,bounds=bounds,method='L-BFGS-B',
            options={'maxiter':150,'ftol':1e-10,'gtol':1e-6,'maxls':40})
        pars=map_pars(r.x);nll,mean=profile(t,s,y,pars)
        allruns.append(dict(success=bool(r.success),status=int(r.status),message=str(r.message),function_evaluations=int(r.nfev),
            parameters=list(pars),mean=mean,negative_log_likelihood=nll,at_bound=[bool(abs(q-a)<1e-5 or abs(q-b)<1e-5) for q,(a,b) in zip(r.x,bounds)]))
    choices=[i for i,r in enumerate(allruns) if r['success']]
    if not choices:raise RuntimeError('No converged training fit; no heldout selection allowed')
    best=min(choices,key=lambda i:allruns[i]['negative_log_likelihood'])
    return dict(kind=kind,chosen=best,allruns=allruns)
def describe(t,z,v):
    # Descriptive counts; no assumption that observed cadences are independent.
    pit=ndtr(z)
    lags={}
    broken=np.r_[0,np.cumsum(np.diff(t)>1.5*120/86400)]
    for k in (1,5,30,120):
        keep=broken[k:]==broken[:-k]
        l,r=z[:-k][keep],z[k:][keep]
        lags[str(k)]=dict(pairs=len(l),correlation=float(np.corrcoef(l,r)[0,1]) if len(l)>1 else None)
    return dict(rows=len(z),mean=float(np.mean(z)),sd=float(np.std(z)),mean_z_squared=float(np.mean(z*z)),pit_deciles=np.histogram(pit,bins=np.linspace(0,1,11))[0].tolist(),
                minimum_z=float(z.min()),maximum_z=float(z.max()),tails={str(k):[int((z<-k).sum()),int((z>k).sum())] for k in (1,2,3,4)},lag_correlations=lags,
                mean_negative_log_density=float(np.mean(.5*(z*z+np.log(v)+math.log(2*math.pi)))))
def main():
    mode,root,repo,out=sys.argv[1:];root,repo,out=map(Path,(root,repo,out))
    if mode=='fit':
        rows=[]
        for sector,sha,n,t,y,s,m in analyze_data(root,repo):
            rows.append(dict(sector=sector,sha=sha,train_rows=n,holdout_rows=len(t)-n,training_median=m,
                             train_end=float(t[n-1]),holdout_start=float(t[n]),fits=[train(t[:n],s[:n],y[:n],kind) for kind in ('white','ou')]))
        # This file is closed before the separate heldout invocation.
        out.write_text(json.dumps(dict(plan_sha=H(plan.read_bytes()),scope='TRAINING_ONLY_FROZEN',fits=rows),indent=2,allow_nan=False)+'\n')
    elif mode=='evaluate':
        frozen=here/'OU_NULL_TRAINING.json';raw=frozen.read_bytes();assert H(raw)=='56f605944003f10601e8114ebb7a20d5ac06eed8be996a26c567e077488940fe';fit=json.loads(raw)
        assert fit['plan_sha']==H(plan.read_bytes()) and fit['scope']=='TRAINING_ONLY_FROZEN'
        results=[]
        for (sector,sha,n,t,y,s,m),r in zip(analyze_data(root,repo),fit['fits'],strict=True):
            assert [sector,sha,n,m]==[r['sector'],r['sha'],r['train_rows'],r['training_median']]
            stats=[]
            for item in r['fits']:
                x=item['allruns'][item['chosen']];pars=x['parameters'];mean=x['mean']
                z,v,ld=trans(t,s,y-mean,pars)
                rec,_,_=trans(t,s,z,pars,True)
                err=float(np.max(abs(rec+mean-y)));assert err<1e-10
                stats.append(dict(kind=item['kind'],parameters=pars,mean=mean,train=describe(t[:n],z[:n],v[:n]),holdout=describe(t[n:],z[n:],v[n:]),roundtrip_max_abs_error=err))
            results.append(dict(sector=sector,sha=sha,models=stats))
        out.write_text(json.dumps(dict(scope='PREDECLARED_REAL_PHOTOMETRY_OU_PREDICTION_NOT_NULL_NOT_FAP',
            plan_sha=H(plan.read_bytes()),frozen_training_sha=H(raw),algebra=algebra_test(),results=results,certifiedIndependentNullUnits=0,FAP=None,calibrationEligible=False),indent=2,allow_nan=False)+'\n')
    else: raise ValueError(mode)
if __name__=='__main__':main()
