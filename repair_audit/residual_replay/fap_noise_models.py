"""Frozen cross-sector correlated-noise diagnostics. No FAP or p values emitted."""
import warnings

import celerite2
from celerite2 import terms
import numpy as np
from scipy.linalg import cho_factor, cho_solve, solve_continuous_lyapunov
from scipy.ndimage import gaussian_filter1d
from scipy.optimize import minimize
from statsmodels.tsa.arima_process import arma_acovf
from statsmodels.tsa.statespace.sarimax import SARIMAX

STEP=1/48
LAGS=(1,4,12,24,48)
W=128
MODELS=("white","celerite_sho_ou","carma21","arma21","welch_bartlett")
def grid(rows):
    if rows.ndim!=2 or len(rows)<100 or rows.shape[1]!=3 or not np.all(np.isfinite(rows[:,:2])):
        raise ValueError("insufficient real photometry")
    stamp=np.floor(rows[:,0]/STEP).astype(np.int64)
    key,idx,count=np.unique(stamp,return_index=True,return_counts=True)
    mederr=rows[:,2][np.isfinite(rows[:,2]) & (rows[:,2]>0)]
    if not len(mederr):raise ValueError("no finite positive FITS-derived errors")
    error=np.where(np.isfinite(rows[:,2]) & (rows[:,2]>0),rows[:,2],np.median(mederr))
    # Equal-weight temporal averages. The diagonal is reported photon-error propagation,
    # not a claim that the non-photon noise is independent within a bin.
    return key,np.add.reduceat(rows[:,1],idx)/count,np.add.reduceat(error**2,idx)/count**2

def carma_term(p):
    amplitude,c,f,remainder=np.exp(p[:4])
    A=np.array([[0.,1.],[-(c*c+f*f),-2*c]])
    B=np.array([[0.,0.],[0.,1.]])
    P=solve_continuous_lyapunov(A,-B)
    C=np.array([1.,remainder])
    var=float(C@P@C)
    sin=float(C@(A+c*np.eye(2))@P@C)/f
    if var<=0 or not np.isfinite(var+sin):raise ValueError("invalid CARMA stationary covariance")
    return terms.ComplexTerm(a=amplitude,b=amplitude*sin/var,c=c,d=f)

def gp_term(kind,p):
    x=np.exp(p)
    if kind=="carma21":return carma_term(p)
    return terms.RealTerm(a=x[0],c=x[1])+terms.SHOTerm(sigma=x[2],rho=x[3],Q=.51+x[4])

def runs(k):
    return np.split(np.arange(len(k)),np.flatnonzero(np.diff(k)!=1)+1)

def windows(k):
    return [q[a:a+W] for q in runs(k) for a in range(0,len(q)-W+1,W)]

def spectrum(y, blocks):
    w=np.hanning(W)
    if not blocks:return None
    return np.mean([abs(np.fft.rfft(w*(y[q]-np.mean(y))))**2/np.sum(w*w) for q in blocks],axis=0)

def fit_models(k,y,d):
    output={}
    output["white"]={"extra":max(float(np.mean(y*y-d)),1e-7),"converged":True}
    t=(k-k[0])*STEP
    for kind in ("celerite_sho_ou","carma21"):
        if kind=="carma21":
            guesses=[[.7,1.,2.,.1,.2],[.7,4.,13.,.12,.2]]
            bounds=[(.0001,20),(.02,80),(.05,100),(.0001,10),(.00001,10)]
        else:
            guesses=[[.5,2.,.5,1.5,1.,.15],[.4,8.,.65,.4,2.,.15]]
            bounds=[(.0001,20),(.02,100),(.01,5),(.12,12),(.01,15),(.00001,10)]
        def loss(p):
            try:
                gp=celerite2.GaussianProcess(gp_term(kind,p))
                gp.compute(t,diag=d+np.exp(p[-1]))
                val=-gp.log_likelihood(y)
                return float(val) if np.isfinite(val) else 1e99
            except (ValueError,np.linalg.LinAlgError,RuntimeError,OverflowError):
                return 1e99
        fits=[minimize(loss,np.log(seed),method="L-BFGS-B",bounds=np.log(bounds),options={"maxiter":240})
              for seed in guesses]
        viable=[r for r in fits if np.isfinite(r.fun) and r.fun<1e90]
        if not viable:
            output[kind]={"converged":False,"reason":"no positive-definite finite optimum"}
        else:
            r=min(viable,key=lambda z:z.fun)
            boundary=bool(np.any(np.isclose(r.x,np.log(bounds)[:,0],atol=1e-5)|np.isclose(r.x,np.log(bounds)[:,1],atol=1e-5)))
            output[kind]={"log_parameters":r.x.tolist(),"converged":bool(r.success),"boundary":boundary}
    dense=np.full(int(k[-1]-k[0]+1),np.nan)
    dense[k-k[0]]=y
    try:
        # Homoskedastic measurement variance included in SARIMAX; do not add FITS errors again at score time.
        with warnings.catch_warnings():
            warnings.simplefilter("ignore")
            r=SARIMAX(dense,order=(2,0,1),trend="n",enforce_stationarity=True,
                      enforce_invertibility=True,measurement_error=True).fit(disp=False,maxiter=180)
        by=dict(zip(r.param_names,r.params))
        output["arma21"]={"ar":[1.,-float(by["ar.L1"]),-float(by["ar.L2"])],
                          "ma":[1.,float(by["ma.L1"])],"sigma2":float(by["sigma2"]),
                          "measurement":float(by["var.measurement_error"]),
                          "converged":bool(r.mle_retvals.get("converged",False))}
    except (ValueError,np.linalg.LinAlgError,RuntimeError,KeyError) as e:
        output["arma21"]={"converged":False,"reason":type(e).__name__}
    blocks=windows(k)
    P=spectrum(y,blocks)
    if P is None or len(blocks)<2:
        output["welch_bartlett"]={"converged":False,"reason":"fewer than two complete 64-hour training blocks"}
    else:
        smooth=gaussian_filter1d(P,1.0)
        smooth=np.maximum(smooth,max(float(np.median(smooth))*.025,1e-8))
        r=np.fft.irfft(smooth,n=W)[:W//2+1]
        r*=1-np.arange(len(r))/(W//2)
        r[0]+=1e-5
        output["welch_bartlett"]={"cov":r.tolist(),"train_blocks":len(blocks),"converged":True}
    return output

def covariance(kind,p,n):
    i=np.arange(n)
    if kind=="white":
        r=np.zeros(n);r[0]=p["extra"]
        return r,True
    if kind in ("celerite_sho_ou","carma21"):
        raw=np.array(p["log_parameters"])
        r=gp_term(kind,raw).get_value(i*STEP)
        r[0]+=np.exp(raw[-1])
        return r,True
    if kind=="arma21":
        r=arma_acovf(p["ar"],p["ma"],nobs=n,sigma2=p["sigma2"])
        r[0]+=p["measurement"]
        return r,False
    r=np.zeros(n)
    q=np.array(p["cov"][:n])
    r[:len(q)]=q
    return r,False

def matrix(k,errors,r,add):
    C=r[np.abs(k[:,None]-k[None,:])].copy()
    if add:C.flat[::len(k)+1]+=errors
    return C

def compare(k,y,d,r,add):
    data=[]
    marginal=r[0]+(d if add else np.zeros(len(y)))
    centered=y-np.mean(y)
    for lag in LAGS:
        j=np.searchsorted(k,k+lag)
        ix=np.where((j<len(k)) & (k[np.minimum(j,len(k)-1)]==k+lag))[0]
        if len(ix)<8:
            data.append(None)
            continue
        j=j[ix]
        den=np.sqrt(np.sum(centered[ix]**2)*np.sum(centered[j]**2))
        pred=r[lag]/np.sqrt(np.mean(marginal[ix])*np.mean(marginal[j]))
        data.append({"lag_hours":lag*.5,"pairs":len(ix),"obs":float(centered[ix]@centered[j]/max(den,1e-14)),
                     "model":float(pred)})
    out={"acf":data,"acf_mae":float(np.mean([abs(q["obs"]-q["model"]) for q in data if q])) if any(data) else None}
    blocks=windows(k)
    obs=spectrum(y,blocks)
    if obs is None:
        out["log_psd_mae"]=None
    else:
        w=np.hanning(W)
        ac=np.correlate(w,w,mode="full")[W-1:]/np.sum(w*w)
        rr=np.pad(r[:W],(0,max(0,W-len(r))))
        a=rr*ac
        if add: a[0]+=float(np.mean([np.sum(w*w*d[ix])/np.sum(w*w) for ix in blocks]))
        exp=a[0]+2*np.cos(2*np.pi*np.arange(1,W)[None,:]*np.arange(W//2+1)[:,None]/W) @ a[1:]
        # Drop DC and the 1st bin, both affected by estimated means/short-window leakage.
        out["log_psd_mae"]=float(np.mean(abs(np.log(np.maximum(obs[2:],1e-10))-np.log(np.maximum(exp[2:],1e-10)))))
        out["psd"]={"observed":obs.tolist(),"model":exp.tolist(),"period_hours":[None]+[W*.5/j for j in range(1,W//2+1)]}
    out["psd_blocks"]=len(blocks)
    q=centered/np.sqrt(marginal)
    out["tail_counts"]={str(j):{"negative":int(np.count_nonzero(q < -j)),"positive":int(np.count_nonzero(q>j))}
                        for j in (2.,3.,4.)}
    out["tail_n"]=len(q)
    C=matrix(k,d,r,add)
    cf=cho_factor(C,lower=True,check_finite=True)
    l=np.tril(cf[0])
    from scipy.linalg import solve_triangular
    # Mean held fixed at its A-only value (normalized to zero on the target-specific scale).
    innovations=solve_triangular(l,y,lower=True)
    out["innovation_3sigma"]=int(np.count_nonzero(abs(innovations)>3))
    out["innovation_sd"]=float(np.std(innovations))
    out["gaussian_nll_per_bin"]=float(np.mean(np.log(np.diag(l)))+.5*np.mean(innovations**2)+.5*np.log(2*np.pi))
    out["bin_variance_by_thirds"]=[float(np.var(z)) for z in np.array_split(y,3)]
    return out

def box(k,period,epoch,hours):
    if not all(np.isfinite([period,epoch,hours])) or not 0<hours/24<period/4:
        raise ValueError("invalid frozen box")
    t=(k+.5)*STEP
    n=np.rint((t-epoch)/period)
    return n,np.abs(t-epoch-n*period)<hours/48

def fixed_gls(k,y,d,r,add,ephem):
    n,inside=box(k,*ephem)
    coverage=int(np.sum(np.unique(n[inside],return_counts=True)[1]>=2))
    if coverage<3 or np.sum(~inside)<30:
        return {"status":"INSUFFICIENT_COVERAGE","covered_transits":coverage}
    C=matrix(k,d,r,add)
    design=np.column_stack([np.ones(len(k)),-inside.astype(float)])
    cf=cho_factor(C,lower=True,check_finite=True)
    inv_design=cho_solve(cf,design)
    cov=np.linalg.inv(design.T@inv_design)
    params=cov@(inv_design.T@y)
    err=float(np.sqrt(cov[1,1]))
    return {"status":"DIAGNOSTIC_ONLY","covered_transits":coverage,"depth":float(params[1]),
            "model_se":err,"signed_z_not_pvalue":float(params[1]/err)}
