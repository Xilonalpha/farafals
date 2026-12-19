"""Evaluate the frozen conditional BLS stress experiment, not an operational FAP."""
import argparse
import csv
import json
from pathlib import Path
import numpy as np
from scipy.stats import beta, genpareto

MODES = ("local_adaptive","local_long","local_ar1","local_ar1_t5")
FIELDS = ("tic","sector","mode","rep","rows","passes","sde","sr","rho1","rho6","rho24",
          "robust_tail","runs","block_median","err_missing")

def upper(k,n,delta=0.05):
    if not 0 <= k <= n or n < 1 or not 0 < delta < 1:
        raise ValueError("invalid exact interval request")
    return 1.0 if k==n else float(beta.ppf(1-delta,k+1,n-k))

def at_looks(samples, looks, models=1, delta=.05):
    """Simultaneous one-sided upper bounds, conditional on fixed model(s)."""
    if not looks or sorted(set(looks)) != list(looks) or looks[0] < 1:
        raise ValueError("looks must be positive, strictly increasing and frozen")
    if models<1 or not 0<delta<1:
        raise ValueError("invalid error allocation")
    return {n:upper(sum(samples[:n]),n,delta/(models*len(looks)))
            for n in looks if n<=len(samples)}

def read(path, manifest):
    expected={(str(t),str(s),m,j) for t,s,n in manifest
              for m in ("observed",)+MODES for j in range(1 if m=="observed" else n)}
    seen={}
    for line in csv.reader(Path(path).read_text().splitlines(), delimiter="\t"):
        if len(line)!=len(FIELDS):
            raise ValueError(f"invalid line {line!r}")
        a=dict(zip(FIELDS,line))
        key=(a["tic"],a["sector"],a["mode"],int(a["rep"]))
        if key in seen or key not in expected:
            raise ValueError(f"unexpected or duplicate {key}")
        vals={k:float(a[k]) for k in FIELDS[4:]}
        if not all(np.isfinite(v) for v in vals.values()) or vals["passes"]<1 or vals["rows"]<20:
            raise ValueError(f"nonfinite/failed replay {key}: {vals}")
        seen[key]=vals
    if seen.keys()!=expected:
        raise ValueError(f"missing replicates {expected-seen.keys()}")
    return seen

def tail_holdout(a):
    # Fixed independent RNG streams, not independent observations or validation of the real null.
    if len(a)<160:return None
    fit=np.asarray(a[:len(a)//2])
    test=np.asarray(a[len(a)//2:])
    out={}
    for frac in [0.75,0.85,0.9]:
        u=float(np.quantile(fit,frac))
        tail=fit[fit>u]-u
        if len(tail)<8 or not np.any(tail>0):continue
        shape,_,scale=genpareto.fit(tail,floc=0)
        if not np.isfinite(shape+scale) or scale<=0:continue
        exceed=len(tail)/len(fit)
        record={"training_exceedances":len(tail),"threshold":u,"shape":float(shape),"scale":float(scale)}
        for prob in [.05,.01,.001]:
            q=float(u+genpareto.isf(prob/exceed,shape,scale=scale))
            if not np.isfinite(q):continue
            k=int(np.count_nonzero(test>q))
            record[str(prob)]={"extrapolated_cut":q,"holdout_exceedances":k,"holdout_n":len(test),
                     "binomial_95_upper":upper(k,len(test)),"holdout_expected_if_correct":len(test)*prob}
        out[str(frac)]=record
    return out

def summary(seen,manifest):
    checks={}
    all_models=len(manifest)*len(MODES)
    for tic,s,n in manifest:
        def key(m,j):return str(tic),str(s),m,j
        obs=seen[key("observed",0)]
        info={}
        for m in MODES:
            controls=[seen[key(m,j)] for j in range(n)]
            tail=[x["sde"] for x in controls]
            k=sum(x>=obs["sde"] for x in tail)
            info[m]={"exceedances":k,"simulations":n,"plugin_rank":(k+1)/(n+1),
                "simultaneous_95_mc_upper":upper(k,n,.05/all_models),
                "prespecified_look_95_mc_upper":at_looks([x>=obs["sde"] for x in tail],[n//2,n],all_models),
                "simulated_max_quantiles":dict(zip(["q50","q90","q95","q99"],map(float,np.quantile(tail,[.5,.9,.95,.99])))),
                "diagnostic_median":{d:float(np.median([x[d] for x in controls])) for d in FIELDS[4:]},
                "gpd_train_holdout":tail_holdout(tail)}
        checks[str(tic)]={"sector":s,"observed":obs,"model_diagnostics":info}
    return {"scope":"model-conditional simulation diagnostics only",
            "model_validated":False,"individual_fap":"UNAVAILABLE","survey_fap":"UNAVAILABLE",
            "trials":checks}

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trace")
    parser.add_argument("manifest")
    args=parser.parse_args()
    man=json.loads(Path(args.manifest).read_text())["runs"]
    print(json.dumps(summary(read(args.trace,man),man),indent=2,allow_nan=False))
if __name__=="__main__":main()
