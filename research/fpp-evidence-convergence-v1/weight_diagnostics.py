"""Log-domain evidence and finite-budget convergence diagnostics; no posterior."""
import math
import numpy as np

FIELDS=("log_evidence","finite","ess","relative_mcse","max_mass","top10_mass","top100_mass")
MIN_ESS=100.0
MAX_RELATIVE_MCSE=0.10
MAX_SINGLE_MASS=0.05
MAX_TOP10_MASS=0.25
MAX_PREFIX_DRIFT=math.log(1.25)
MAX_SEED_RANGE=math.log(2.0)

def calculate(log_weights):
    w=np.asarray(log_weights,dtype=float)
    if w.ndim!=1 or w.size<2 or np.isnan(w).any() or np.isposinf(w).any():
        raise ValueError("INVALID_LOG_WEIGHTS")
    finite=w[np.isfinite(w)]
    n=int(w.size)
    k=int(finite.size)
    if k==0:
        return (None,0,None,None,None,None,None)
    high=float(finite.max())
    scaled=np.exp(finite-high)
    s=float(np.sum(scaled,dtype=np.float64))
    s2=float(np.sum(scaled*scaled,dtype=np.float64))
    ess=min(float(k),s*s/s2)
    if not (ess>=1-1e-12 and math.isfinite(ess)):
        raise ValueError("INVALID_WEIGHT_ESS")
    ess=max(ess,1.0)
    rel=math.sqrt(max(0.0,(n/ess-1)/(n-1)))
    def top(m):
        if k<=m: return 1.0
        return min(1.0,float(np.partition(scaled,-m)[-m:].sum(dtype=np.float64))/s)
    # The denominator is all N draws, including geometrically suppressed zeros.
    z=high+math.log(s)-math.log(n)
    return (z,k,ess,rel,min(1.0,1.0/s),top(10),top(100))

def numerical_scope_pass(prefix50,prefix100):
    z50=prefix50[0];z,k,ess,mcse,maxmass,top10,_=prefix100
    return (z50 is not None and z is not None and
        ess>=MIN_ESS and mcse<=MAX_RELATIVE_MCSE and
        maxmass<=MAX_SINGLE_MASS and top10<=MAX_TOP10_MASS and
        abs(z-z50)<=MAX_PREFIX_DRIFT)

def replicate_summary(values):
    z=[float(x) for x in values if x is not None]
    if len(z)!=len(values) or len(z)<2:
        return {"range":None,"sd_log":None,"relative_sd_evidence":None,
                "relative_mcse_replicates":None,"within_factor_two":False}
    a=np.asarray(z)
    scaled=np.exp(a-a.max())
    mean=float(scaled.mean())
    sd=float(scaled.std(ddof=1))
    return {"range":float(a.max()-a.min()),"sd_log":float(a.std(ddof=1)),
        "relative_sd_evidence":sd/mean,
        "relative_mcse_replicates":sd/(mean*math.sqrt(a.size)),
        "within_factor_two":bool(a.max()-a.min()<=MAX_SEED_RANGE)}

def contrast_range(values):
    if any(v is None for v in values) or len(values)<2:
        return {"range":None,"within_factor_two":False}
    a=np.asarray(values,dtype=float)
    return {"range":float(a.max()-a.min()),
            "within_factor_two":bool(a.max()-a.min()<=MAX_SEED_RANGE)}
