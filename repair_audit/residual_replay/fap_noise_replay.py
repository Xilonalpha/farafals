"""Separate discovery/training and confirmation/validation on official TESS FITS."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import warnings

import numpy as np
from fap_method_pilot import ENGINE, engine_slice
from fap_noise_inputs import sha, write
from fap_noise_models import grid, box, covariance, fixed_gls, compare, fit_models

ROOT=Path(__file__).resolve().parent
TESS_BTJD_ZERO=2457000.0
CATALOG_WASP=(3.28878703,2458827.416215-TESS_BTJD_ZERO,3.420)
def extract(role,tic,sector,f,jar,out):
    r=subprocess.run(["java","-Xmx850m","-jar",str(jar),role,str(tic),str(sector),str(f)],
                     text=True,capture_output=True,check=True)
    (out/f"{role}-{tic}.tsv").write_text(r.stdout)
    h,*lines=r.stdout.splitlines()
    fields=h.split("\t")
    a=np.array([[float(z) for z in l.split("\t")] for l in lines],dtype=float)
    if role=="A" and len(fields)==8 and fields[0]=="LOCK":
        lock=None
        if fields[1]=="SIGNIFICANT_TRANSIT":
            lock=list(map(float,fields[2:5]))
            if not (0<lock[2]/24<lock[0]/4):lock=None
    elif role=="B" and len(fields)==2 and fields[0]=="NO_SEARCH":
        lock=None
    else:raise ValueError(f"unrecognized production output {fields}")
    return fields,grid(a),lock

def exclude(k,ephem):
    if ephem is None:return np.ones(len(k),dtype=bool)
    # Fixed ±one duration around locked predicted centres for noise only; GLS retains the candidate data.
    p,e,h=ephem
    t=(k+.5)/48
    cyc=(t-e)/p
    return abs(cyc-np.rint(cyc))*p>=h/24

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("role",choices=["A","B"])
    parser.add_argument("out",type=Path)
    a=parser.parse_args()
    o=a.out
    roster=o/"roster.json"
    if sha(roster)!=(o/"roster.sha256").read_text().strip():raise ValueError("roster drift")
    source=(engine_slice(ENGINE.read_text())+(ROOT/"FapNoiseModels.kt.in").read_text())
    source_sha=hashlib.sha256(source.encode()).hexdigest()
    raw_sha=sha(ENGINE)
    data=json.loads(roster.read_text())
    fits=json.loads((o/f"fits-{a.role}.json").read_text())
    if a.role=="B":
        freeze=o/"freeze.json"
        if sha(freeze)!=(o/"freeze.sha256").read_text().strip():raise ValueError("discovery lock differs")
        frozen=json.loads(freeze.read_text())
        if frozen["engine_slice_sha256"]!=source_sha or frozen["roster_sha256"]!=sha(roster) or frozen["engine_sha256"]!=raw_sha:
            raise ValueError("engine/roster changed after fitting")
    else:
        frozen={"scope":"offline only","engine_slice_sha256":source_sha,"engine_sha256":raw_sha,
                "roster_sha256":sha(roster),"targets":{}}
    with TemporaryDirectory() as td:
        src=Path(td)/"Noise.kt"
        jar=Path(td)/"Noise.jar"
        src.write_text(source)
        subprocess.run(["kotlinc",str(src),"-include-runtime","-d",str(jar)],check=True)
        for row in data["targets"]:
            tic=str(row["tic"])
            f=o/f"fits-{a.role}"/row[a.role]
            if sha(f)!=fits[tic]["sha256"]:raise ValueError(f"FITS drift for {tic}")
            h,(k,y,d),lock=extract(a.role,tic,row["s"+a.role.lower()],f,jar,o)
            if a.role=="A":
                if row["role"]=="ENGINEERING_POSITIVE":
                    mask=exclude(k,CATALOG_WASP) & exclude(k,lock)
                else:mask=exclude(k,lock)
                if mask.sum()<100:raise ValueError("training uncovered")
                center=float(np.median(y[mask]))
                scale=max(float(1.4826*np.median(abs(y[mask]-center))),1e-8)
                fitted=fit_models(k[mask],(y[mask]-center)/scale,d[mask]/scale**2)
                frozen["targets"][tic]={"header_A":h,"a_lock":lock,"center":center,"scale":scale,
                                            "bins_train":int(mask.sum()),"fits_A_sha256":sha(f),"models":fitted}
                print("FROZEN",tic,h[1],lock,[(m,p.get("converged")) for m,p in fitted.items()],flush=True)
            else:
                fr=frozen["targets"][tic]
                if sha(f)==fr["fits_A_sha256"]:raise ValueError("same FITS reused")
                # Expand scalar epoch errors analytically elsewhere; BLS point solution has none.
                # Preserve disjoint zero-overlap interval, not a claim of independent stochastic errors.
                a_times=np.loadtxt(o/f"A-{tic}.tsv",skiprows=1,usecols=(0,))
                if k[0]*1/48<=np.max(a_times):raise ValueError("A and B time ranges overlap")
                mask=exclude(k,fr["a_lock"])
                if row["role"]=="ENGINEERING_POSITIVE":mask &= exclude(k,CATALOG_WASP)
                if mask.sum()<100:raise ValueError("test uncovered")
                y=(y-fr["center"])/fr["scale"]
                d=d/fr["scale"]**2
                conv={}
                for kind,p in fr["models"].items():
                    if not p.get("converged",False):
                        conv[kind]={"status":"FIT_NOT_CONVERGED","fit":p};continue
                    try:
                        r,add=covariance(kind,p,max(128,int(k[-1]-k[0]+1)))
                        res=compare(k[mask],y[mask],d[mask],r,add)
                        res["status"]="DIAGNOSTIC_ONLY"
                        res["parameter_bound"]=bool(p.get("boundary",False))
                        res["a_only_fixed"]=fixed_gls(k,y,d,r,add,fr["a_lock"]) if fr["a_lock"] else {"status":"NO_A_CANDIDATE"}
                        if row["role"]=="ENGINEERING_POSITIVE":
                            res["catalog_positive_check"]=fixed_gls(k,y,d,r,add,CATALOG_WASP)
                        conv[kind]=res
                    except (ValueError,np.linalg.LinAlgError,RuntimeError) as e:
                        conv[kind]={"status":"MODEL_CHECK_FAILED","reason":type(e).__name__,"detail":str(e)}
                result={"tic":int(tic),"sector_A":row["sa"],"sector_B":row["sb"],"role":row["role"],"a_only_lock":fr["a_lock"],
                        "fits_B_sha256":sha(f),"header_B":h,"noise_checks":conv,"operational_fap":"UNAVAILABLE"}
                write(o/f"summary-{tic}.json",result)
                for m,ctx in conv.items():
                    print("HOLDOUT",tic,row["role"],m,ctx["status"],"ACF-MAE",ctx.get("acf_mae"),
                          "PSD-MAE",ctx.get("log_psd_mae"),"NLL",ctx.get("gaussian_nll_per_bin"),
                          "negative tail3sigma",(ctx.get("tail_counts") or {}).get("3.0"),
                          "WAVE",[(q["obs"],q["model"]) if q else None for q in ctx.get("acf",[])],
                          "thirds",ctx.get("bin_variance_by_thirds"),
                          "A-FIXED",ctx.get("a_only_fixed"),"CATALOG",ctx.get("catalog_positive_check"),flush=True)
    if a.role=="A":
        write(o/"freeze.json",frozen)
        (o/"freeze.sha256").write_text(sha(o/"freeze.json")+"\n")
    else:
        summaries=[json.loads((o/f"summary-{r['tic']}.json").read_text()) for r in data["targets"]]
        write(o/"summary.json",dict(targets=summaries,operational_fap="UNAVAILABLE",null_labels=0,
                                             a_lock_sha256=sha(o/"freeze.json"),prereg_roster_sha256=sha(roster)))

if __name__=="__main__":main()
