"""Reference projections, independent nuisance fits, and non-operational TESS diagnostics."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import warnings

import numpy as np
from scipy.linalg import cholesky, solve_triangular
from fap_method_pilot import ENGINE,engine_slice
from fap_noise_inputs import sha,write
from fap_noise_models import grid,STEP,fit_models,covariance,matrix
from fap_selective import materialize,WASP_EPHEM,WASP
from fap_invariance_math import (q_orth,block_ids,enumerate_p,gaussian_kl_tv,group_kl_tv,orbit_lr_bound,
                                 conservative_orbit,gaussian_eigen_envelope)

PLAN={"wasp":{"tic":WASP,"training":[2,4],"heldout":[97,98],"period":WASP_EPHEM[0],
              "epoch":WASP_EPHEM[1],"hours":WASP_EPHEM[2],"p_sigma":4.4e-7,"epoch_sigma":5.7e-5,
              "kind":"ENGINEERING_POSITIVE"},
      "comparison":{"tic":233535182,"training":[20],"heldout":[21],"period":2.71,"epoch_offset":.33,
                    "hours":3.0,"kind":"UNADJUDICATED_PSEUDO_EPHEMERIS"}}
GAPS=(0.,1.5,4.,8.,12.)
MODELS=("celerite_sho_ou","carma21")
def execute(jar,f,tic,s,out,part):
    r=subprocess.run(["java","-Xmx850m","-jar",str(jar),str(f),str(tic),str(s)],
                     capture_output=True,text=True,check=True)
    (out/f"{part}-{tic}-{s}.tsv").write_text(r.stdout)
    h,*lines=r.stdout.splitlines()
    q=h.split("\t")
    if len(q)!=4 or q[:3]!=["PARSED",str(tic),str(s)] or int(q[3])!=len(lines):
        raise ValueError("Kotlin TSV mismatch")
    vals=np.array([[float(z) for z in l.split("\t")] for l in lines])
    if not(np.diff(vals[:,0])>0).all():raise ValueError("FITS times not ordered")
    return grid(vals)

def maskoff(k,ep,p,h):
    t=(k+.5)*STEP
    delta=t-ep-p*np.rint((t-ep)/p)
    return abs(delta)>2*h/24

def train(obs,spec):
    _,y,_=obs[0]
    cen=float(np.median(y))
    scale=float(1.4826*np.median(abs(y-cen)))
    if scale<=0:raise ValueError("degenerate training")
    selection=[]
    for (k,y,d) in obs:
        keep=maskoff(k,spec["epoch"],spec["period"],spec["hours"])
        selection.append(tuple(z[keep] for z in (k,y,d)))
    if len(selection)==1:
        selection=[tuple(z[st] for z in selection[0]) for st in (slice(None,len(selection[0][0])//2),
                                                                  slice(len(selection[0][0])//2,None))]
    models=[]
    for k,y,d in selection:
        fit=fit_models(k,(y-cen)/scale,d/scale**2)
        models.append({key:fit[key] for key in MODELS})
    return {"center":cen,"scale":scale,"models_A_and_A_alt":models}
def broaden(spec,ns):
    # upper envelope when Cov(T0,P) unpublished; fixed external sensitivity only.
    return 3*(spec.get("epoch_sigma",0.)+abs(ns)*spec.get("p_sigma",0.))
def contrasts(obs,spec):
    keys=[]; prec=[]; flux=[]; epoch=[]; starts=[];ends=[];weights=[]
    for k,y,d in obs:
        t=(k+.5)*STEP
        p,e,h=[spec[u] for u in ("period","epoch","hours")]
        n=np.rint((t-e)/p).astype(int)
        for j in np.unique(n):
            center=e+j*p
            half=h/48+broaden(spec,j)
            scale=t-center
            wtime=4*half
            mask=(n==j)&(abs(scale)<wtime)
            # Fractional exposure weights on the fixed 30 min grid.
            x=np.clip((np.minimum(scale+STEP/2,half)-np.maximum(scale-STEP/2,-half))/STEP,0,1)
            if np.count_nonzero(mask&(x>.5))<4 or np.count_nonzero(mask&(scale<-1.5*half))<5 or np.count_nonzero(mask&(scale>1.5*half))<5:
                continue
            u=q_orth(x[mask],scale[mask])
            weights.append(u)
            keys.append(k[mask]);prec.append(d[mask]);flux.append(y[mask])
            epoch.append(int(j));starts.append(float(t[mask][0]));ends.append(float(t[mask][-1]))
    if len(epoch)<2 or len(epoch)>40 or len(epoch)!=len(set(epoch)):
        raise ValueError(f"unusable or overlapping events: {epoch}")
    H=np.zeros((len(weights),sum(map(len,weights))));at=0
    for i,w in enumerate(weights):
        H[i,at:at+len(w)]=w
        at+=len(w)
    return np.concatenate(keys),np.concatenate(prec),np.concatenate(flux),H,np.array(starts),np.array(ends),epoch

def fit_cov(k,d,H,m,p):
    r,add=covariance(m,p,max(128,int(k.max()-k.min()+1)))
    C=H@matrix(k,d,r,add)@H.T
    return (C+C.T)/2
def report_groups(d,C_main,C_alt,starts,ends,sector_ids):
    output=[]
    for gap in (*GAPS,"entire_sectors"):
        ids=sector_ids if gap=="entire_sectors" else block_ids(starts,ends,gap)
        blocks=np.bincount(ids,weights=d)
        n,num=enumerate_p(blocks)
        C_ref=np.where(ids[:,None]==ids[None,:],C_main,0.)
        # If the alternative covariance actually equalled P, this is a finite-sample marginal TV upper bound.
        kl,tv=group_kl_tv(np.zeros(len(d)),C_alt,C_ref)
        delta=orbit_lr_bound(d,C_alt,ids)
        output.append(dict(min_gap_days=gap,groups=len(blocks),tail=n,orbit=num,
                      raw_rank_if_exact=n/num,plugin_gaussian_marginal_tv=tv,plugin_gaussian_kl=kl,
                      plugin_orbit_log_ratio_upper=delta,plugin_orbit_mass_if_cov_true=conservative_orbit(n/num,delta)))
    return output
def cross(obs,spec,frozen):
    k,d,y,H,start,end,n=contrasts(obs,spec)
    sector_ids=np.searchsorted([int(k[-1])*STEP+STEP for k,_,_ in obs],start)
    y=(y-frozen["center"])/frozen["scale"];d=d/frozen["scale"]**2
    v=H@y
    result={}
    for m in MODELS:
        params0,params1=[v[m] for v in frozen["models_A_and_A_alt"]]
        if not params0.get("converged")or not params1.get("converged"):
            result[m]={"status":"A_FIT_UNAVAILABLE","fit_training":params0,"fit_alt":params1};continue
        C=fit_cov(k,d,H,m,params0)
        P=fit_cov(k,d,H,m,params1)
        L=cholesky(C,lower=True)
        z=solve_triangular(L,v,lower=True)
        U=solve_triangular(L,P,lower=True)
        R=solve_triangular(L,U.T,lower=True).T
        a=solve_triangular(L,np.ones(len(v)),lower=True)
        count,total=enumerate_p(z*a)
        kl,tv=gaussian_kl_tv(np.zeros(len(z)),R)
        delta=orbit_lr_bound(z,R,np.arange(len(z)))
        result[m]=dict(status="DIAGNOSTIC_ONLY",raw_grouping=report_groups(v,C,P,start,end,sector_ids),
             whitened_rank_if_exact=count/total,whitened_orbit_size=total,white_compared_eigenvalues=np.linalg.eigvalsh(R).tolist(),
             plug_in_kl=kl,plug_in_tv=tv,plug_in_orbit_log_ratio_upper=delta,
             plug_in_orbit_mass_upper=conservative_orbit(count/total,delta),training_cov=C.tolist(),alternate_cov=P.tolist())
    preserved=dict(blocks=len(n),cycles=n,starts=start.tolist(),ends=end.tolist(),contrasts=v.tolist(),
           exposure_and_ephemeris_roles=spec,minimum_orthogonalized_separation_days=float(np.min(start[1:]-end[:-1])),
           conditional_gaussian_eigen_budget_eta003=gaussian_eigen_envelope(len(n),.003),
           results=result,declared_null_membership="NOT_ESTABLISHED",certified_FAP="UNAVAILABLE")
    return preserved

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("out",type=Path)
    parser.add_argument("--kotlinc",default="kotlinc")
    x=parser.parse_args();out=x.out.resolve()
    (out/"indexes").mkdir(parents=True,exist_ok=True)
    (out/"fits").mkdir(exist_ok=True)
    write(out/"preregistered.json",PLAN)
    source=engine_slice(ENGINE.read_text())+(Path(__file__).parent/"FapInvarianceProjection.kt.in").read_text()
    with TemporaryDirectory() as td:
        src=Path(td)/"Project.kt";src.write_text(source)
        jar=Path(td)/"project.jar"
        subprocess.run([x.kotlinc,str(src),"-include-runtime","-d",str(jar)],check=True)
        summary={}
        for name,plan in PLAN.items():
            tic=plan["tic"]; a=[]; b=[]; pa=[];pb=[]
            for s in plan["training"]:
                f,meta=materialize(out,tic,s)
                pa.append(meta);a.append(execute(jar,f,tic,s,out,"TRAIN"))
            spec=dict(plan)
            if "epoch" not in spec:spec["epoch"]=a[0][0][0]*STEP+spec["epoch_offset"]
            lock=train(a,spec)
            lockp=out/f"{name}-freeze.json"
            write(lockp,dict(freeze=lock,ephemeris=spec,raw_inputs=pa))
            signature=sha(lockp)
            print("FROZEN",name,signature,flush=True)
            for s in plan["heldout"]:
                if signature!=sha(lockp):raise ValueError("model altered during validation")
                f,meta=materialize(out,tic,s)
                pb.append(meta);b.append(execute(jar,f,tic,s,out,"HOLDOUT"))
            if max(int(k[-1]) for k,_,_ in a)>=min(int(k[0]) for k,_,_ in b):raise ValueError("training overlaps B")
            r=cross(b,spec,lock);r.update(train=pa,holdout=pb,lock_sha256=signature)
            summary[name]=r
            print("HELDOUT",name,r["blocks"],r["minimum_orthogonalized_separation_days"],flush=True)
            for m,p in r["results"].items():
                print("BOUNDS",name,m,p["status"],"TV between fitted models only",p.get("plug_in_tv"),
                      "conditional raw vs conservative (if estimated model true)",
                      [(d["min_gap_days"],d["groups"],d["raw_rank_if_exact"],d["plugin_gaussian_marginal_tv"],d["plugin_orbit_mass_if_cov_true"]) for d in p.get("raw_grouping",[])],
                      "whitened rank",p.get("whitened_rank_if_exact"),flush=True)
        write(out/"summary.json",dict(experiment=summary,engine_sha256=sha(ENGINE),
                                    engine_extract_sha256=hashlib.sha256(source.encode()).hexdigest(),
                                    no_FAP_activated=True))
if __name__=="__main__":main()
