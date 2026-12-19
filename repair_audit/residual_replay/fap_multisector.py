"""Fixed-ephemeris, separated TESS sector diagnostics. Does not report a FAP."""
import argparse
import hashlib
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

from fap_invariance import (
    ENGINE, WASP, WASP_EPHEM, contrasts, engine_slice, execute, materialize, sha, write,
)

# Predeclare order, ephemeris and cuts before reading the outcomes. The positive
# engineering target is known to transit, never used as a null. Sector eligibility
# comes from the independently published SPOC roster, not the signs of its flux.
PLAN = {
    "known_positive": {
        "tic": WASP, "training": [2], "heldout": [1,5,9,13,27,32,38,64,69,97,98],
        "period": WASP_EPHEM[0], "epoch": WASP_EPHEM[1], "hours": WASP_EPHEM[2],
        "p_sigma": 4.4e-7, "epoch_sigma": 5.7e-5,
        "kind": "ENGINEERING_POSITIVE_NOT_NULL",
        "sector_source": "https://exofop.ipac.caltech.edu/tess/target.php?id=25155310",
        "ephemeris_source": "https://exoplanetarchive.ipac.caltech.edu/overview/wasp-126",
    },
    "unadjudicated_comparison": {
        "tic": 233535182, "training": [20], "heldout": [21],
        "period": 2.71, "epoch_offset": .33, "hours": 3.0,
        "kind": "PSEUDO_EPHEMERIS_NOT_NULL",
    },
}
SEPARATION_DAYS = (0., 4., 8., 12.)

def separated_groups(sectors, gap):
    """Merge consecutive retained sector supports with too short a gap."""
    groups = []
    for row in sorted(sectors,key=lambda item:item["support_start_btjd"]):
        lo,hi = row["support_start_btjd"],row["support_end_btjd"]
        if lo > hi:
            raise ValueError("Invalid sector support")
        if groups and lo <= groups[-1]["last_btjd"]+gap:
            group=groups[-1]; group["last_btjd"]=max(hi,group["last_btjd"])
            group["sectors"].append(row["sector"])
            group["equal_sector_score_sum"]+=row["sector_mean_depth_ppm"]
        else:
            groups.append(dict(sectors=[row["sector"]],last_btjd=hi,
                equal_sector_score_sum=row["sector_mean_depth_ppm"]))
    return groups

def one_group_budget(g):
    if g <= 0:
        return None
    return dict(G=g, necessary_power_budget_only=0.01**(1.0/g),
                min_rank_if_joint_exact_uniform=2.0**(-g),
                can_reach_one_percent_if_exact=(g>=7))

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out",type=Path)
    parser.add_argument("--kotlinc",default="kotlinc")
    args=parser.parse_args()
    out=args.out.resolve()
    for path in (out,out/"indexes",out/"fits"):
        path.mkdir(parents=True,exist_ok=True)
    plan_path=out/"preregistered-multisector.json"
    write(plan_path,dict(targets=PLAN,sector_separation_days=SEPARATION_DAYS,
         no_FAP_activated=True))
    plan_sha=sha(plan_path)
    here=Path(__file__).parent
    source=engine_slice(ENGINE.read_text())+(here/"FapInvarianceProjection.kt.in").read_text()
    summary={}
    with TemporaryDirectory() as td:
        src=Path(td)/"Project.kt";src.write_text(source)
        jar=Path(td)/"project.jar"
        subprocess.run([args.kotlinc,str(src),"-include-runtime","-d",str(jar)],check=True)
        for label,plan in PLAN.items():
            tic=plan["tic"]; train=[]; spec=dict(plan)
            reference_flux=None
            for s in plan["training"]:
                raw,meta=materialize(out,tic,s)
                obs=execute(jar,raw,tic,s,out,"MULTI-TRAIN")
                train.append(meta)
                from statistics import median
                reference_flux=float(median(obs[1]))
                if not reference_flux>0:
                    raise ValueError("Nonpositive reference flux")
                # First cadence only, not a feature from training flux.
                if "epoch" not in spec:
                    from fap_noise_models import STEP
                    spec["epoch"]=float(obs[0][0]*STEP+plan["epoch_offset"])
            lock_path=out/f"{label}-multisector-freeze.json"
            write(lock_path,dict(ephemeris=spec,training=train,reference_flux=reference_flux,preregistration_sha256=plan_sha))
            lock_sha=sha(lock_path)
            print("FROZEN",label,lock_sha,flush=True)
            rows=[]; excluded=[]
            for s in plan["heldout"]:
                if sha(lock_path)!=lock_sha or sha(plan_path)!=plan_sha:
                    raise ValueError("Frozen experiment changed")
                raw,meta=materialize(out,tic,s)
                obs=execute(jar,raw,tic,s,out,"MULTI-HOLDOUT")
                try:
                    k,d,y,H,start,end,n=contrasts([obs],spec)
                except ValueError as exc:
                    if not str(exc).startswith("unusable or overlapping events:") or "[]" not in str(exc):
                        # A single covered epoch also fails the predeclared two-epoch rule.
                        import ast
                        if not str(exc).startswith("unusable or overlapping events:"):
                            raise
                        cycles=ast.literal_eval(str(exc).split(":",1)[1].strip())
                        if len(cycles)>=2:
                            raise
                    excluded.append(dict(sector=s,reason="INSUFFICIENT_COVERED_EVENTS",source=meta))
                    continue
                dppm=(H@y)*(1e6/reference_flux)
                rows.append(dict(sector=s,source=meta,cycles=n,depths_ppm=dppm.tolist(),
                     support_start_btjd=float(start[0]),support_end_btjd=float(end[-1]),
                     sector_mean_depth_ppm=float(dppm.mean())))
            groupings=[]
            for gap in SEPARATION_DAYS:
                groups=separated_groups(rows,gap)
                groupings.append(dict(min_gap_days=gap,groups=groups,
                    favorable=sum(g["equal_sector_score_sum"]>0 for g in groups),
                    diagnostic_budget=one_group_budget(len(groups))))
            summary[label]=dict(rows=rows,excluded=excluded,groups=groupings,
                         depth_unit="ppm relative to frozen training median, not a sector-specific normalized transit-depth estimate",
                         declared_null_membership="NOT_ESTABLISHED",certified_FAP="UNAVAILABLE")
            print("HELDOUT",label,"retained",len(rows),"insufficient",len(excluded),
                  [(g["min_gap_days"],len(g["groups"]),g["favorable"]) for g in groupings],flush=True)
    write(out/"multisector-summary.json",dict(experiment=summary,
          engine_sha256=sha(ENGINE),preregistration_sha256=plan_sha,
          engine_extract_sha256=hashlib.sha256(source.encode()).hexdigest(),
          no_FAP_activated=True))

if __name__=="__main__":
    main()
