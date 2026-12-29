"""Published eclipsing-binary mechanism controls with heldout real SPOC FITS; no FAP."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import csv
from collections import Counter
import hashlib
import json
import math
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
import unittest

from fap_method_pilot import ENGINE,engine_slice
from fap_noise_inputs import download,sha,write,INDEX
from fap_selective import path_index,materialize,FAMILY,WASP

CATALOG="https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv"
README=CATALOG.replace("_cat.csv","_readme.txt")
DOI="https://doi.org/10.17909/t9-9gm4-fx30"
DISCOVERY=(1,2,4,8,11,12,13)
HELDOUT=(27,29,32,34,37,39,62,69)
STRATA=((.6,2.),(2.,5.),(5.,12.))
EACH=4
SALT="SINTESYS-2026-12-19-marginal-adjudicated-mechanism-v1"
ROOT=Path(__file__).parent
EXCLUSIONS={WASP,233535182,167418703,54962195,388106759,231077395,29831208,25132999,
            294781547,25155984,*(v[0] for v in FAMILY),
            *(v["tic_id"] for v in json.loads((ROOT/"pilot_2026_12_19_roster.json").read_text())["observations"])}
MIN_REPEAT_WINDOWS=3

def parse(path):
    with path.open(encoding="utf-8-sig",newline="") as stream:
        r=csv.DictReader(line for line in stream if not line.startswith("#"))
        needed={"tess_id","signal_id","source","bjd0","period","sectors","prim_width_pf"}
        if not needed.issubset(r.fieldnames or ()):
            raise ValueError(f"Unexpected MAST TESS-EB catalogue schema: {r.fieldnames}")
        total=0;rows={};multiplicity={};counts=Counter()
        for o in r:
            total+=1
            tic=int(o["tess_id"])
            multiplicity[tic]=multiplicity.get(tic,0)+1
            if o["source"].strip().casefold() not in ("lcf","light curve file (lcf)"):
                counts["not_LCF"]+=1
                continue
            try:
                p=float(o["period"]); e=float(o["bjd0"]); w=float(o["prim_width_pf"])
            except (TypeError,ValueError):
                counts["missing_or_malformed_numeric_fields"]+=1
                continue
            h=w*p*24
            if not (math.isfinite(e) and 1000<e<2500):
                counts["not_primary_release_BTJD_range"]+=1
                continue
            if not (math.isfinite(h) and .55<=h<min(16.,4*p)):
                counts["duration_outside_predeclared_geometry_support"]+=1
                continue
            counts["valid_LCF_geometry_rows"]+=1
            rows[tic]=dict(tic=tic,signal_id=int(o["signal_id"]),catalog_row=total,
                period=p,epoch_btjd=e,width_hours=h,source=o["source"],
                published_sectors=sorted(set(map(int,re.findall(r"\d+",o["sectors"])))),
                catalog_ephemeris_only_diagnostic=True)
        if total<4000:
            raise ValueError(f"Unexpectedly short MAST TESS-EB catalogue {total}")
    unique={tic:row for tic,row in rows.items() if multiplicity[tic]==1}
    counts["usable_unique_LCF_TICs"]=len(unique)
    return total,unique,dict(counts)

def selected(rows,index):
    by=[[] for _ in STRATA]
    counts=Counter()
    for tic,o in rows.items():
        if tic in EXCLUSIONS:
            counts["earlier_replay_exclusions"]+=1
            continue
        a=[s for s in DISCOVERY if s in o["published_sectors"] and len(index[s].get(tic,()))==1]
        b=[s for s in HELDOUT if len(index[s].get(tic,()))==1]
        if not a:
            counts["no_unique_published_A_SPOC_product"]+=1
            continue
        if not b:
            counts["no_unique_later_B_SPOC_product"]+=1
            continue
        counts["matched_A_and_B_before_period_strata"]+=1
        # Earliest catalogued discovery and first actual independent-release sector,
        # both based on archive indexes only.
        a,b=a[0],b[0]
        if not a<=26<b:
            raise ValueError("Heldout sector is not past the labelled release")
        for j,(lo,hi) in enumerate(STRATA):
            if lo<=o["period"]<hi:
                by[j].append(dict(**o,A=a,B=b,
                     A_file=next(iter(index[a][tic])),B_file=next(iter(index[b][tic]))))
    for arr in by:
        arr.sort(key=lambda o:(hashlib.sha256(f"{SALT}:{o['tic']}".encode()).digest(),o["tic"]))
    counts["matched_all_period_strata"]=sum(map(len,by))
    return [len(a) for a in by],[r for a in by for r in a[:EACH]],dict(counts)

def kotlin(jar,path,tic,s,*ephem):
    output=subprocess.run(["java","-Xmx1500m","-jar",str(jar),str(path),str(tic),str(s),*map(str,ephem)],
                          check=True,text=True,capture_output=True)
    return [line.split("\t") for line in output.stdout.splitlines()]

def ephemeris_usable(p,e,h):
    return (all(math.isfinite(x) for x in (p,e,h)) and p>0 and e>0 and 0<h<4*p)

def discovery(jar,out,o):
    tic,s=o["tic"],o["A"]
    f,meta=materialize(out,tic,s)
    if f.name!=o["A_file"]:
        raise ValueError("Frozen A MAST product drift")
    result,=kotlin(jar,f,tic,s)
    if len(result)!=9 or result[:3]!=["DISCOVERY",str(tic),str(s)]:
        raise ValueError("Unexpected Kotlin BLS result")
    p,e,h=map(float,result[4:7])
    status=result[3]
    ephem=[p,e,h] if status=="SIGNIFICANT_TRANSIT" and ephemeris_usable(p,e,h) else None
    return dict(tic=tic,status=status,projectable_ephemeris=ephem,n_cadences=int(result[7]),
                last_btjd=float(result[8]),source=meta)

def replay_fixed(jar, f, tic, s, ephem, a_end):
    rows=kotlin(jar,f,tic,s,*ephem)
    fixed=rows.pop()
    if (len(fixed)!=10 or fixed[:3]!=["FIXED",str(tic),str(s)] or int(fixed[4])!=len(rows)
            or not a_end<float(fixed[8])):
        raise ValueError("Kotlin fixed result mismatch or overlapping A/B")
    # The source reuses the already-tested Kotlin fixed-geometry implementation.
    # Its orbit-rank fields are deliberately discarded because symmetry is not
    # established and these binary signals are not statistical nulls.
    events=[]
    for row in rows:
        kind,cycle,n1,n2,n3,contrast=row
        if kind!="EVENT":
            raise ValueError("Unexpected Kotlin event")
        events.append(dict(cycle=int(cycle),window_samples=list(map(int,(n1,n2,n3))),
                           contrast_scaled_absolute_flux=int(contrast)))
    n_positive=sum(r["contrast_scaled_absolute_flux"]>0 for r in events)
    return dict(n_observed=int(fixed[7]),n_covered=len(events),n_positive=n_positive,events=events,
         deliberately_simple_redetection_flag=len(events)>=MIN_REPEAT_WINDOWS and n_positive==len(events),
         score_units="Kotlin absolute signed flux-rate contrast times 10^6; not ppm or p-value")

def mechanism_match(A, frozen_B, catalog):
    if not A or frozen_B is None or not frozen_B["events"]:
        return dict(status="NOT_ASSESSED")
    p,e,_=A
    q=catalog["period"]; anchor=catalog["epoch_btjd"]
    tol=max(.04,catalog["width_hours"]/48)
    factor=min((.5,1.,2.), key=lambda h: abs(p/(q*h)-1))
    period_error=abs(p/(q*factor)-1)
    centers=[e+p*r["cycle"] for r in frozen_B["events"]]
    agree=sum(abs(t-anchor-q*round((t-anchor)/q))<=tol for t in centers)
    label="PRIMARY_TIMING_COMPATIBLE" if period_error<=.02 and agree/len(centers)>=.8 else "NOT_PRIMARY_TIMING_COMPATIBLE"
    return dict(status=label, candidate_period_alias=factor, relative_period_error=period_error,
                n_matching_primary_windows=agree,n_covered_candidate_windows=len(centers),phase_tolerance_days=tol)

def main(argv=None):
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("out",type=Path)
    cli.add_argument("--kotlinc",default="kotlinc")
    args=cli.parse_args(argv);out=args.out.resolve()
    for path in ("fits","indexes"):
        (out/path).mkdir(parents=True,exist_ok=True)
    plan=out/"eb-preregistered.json"
    write(plan,dict(catalogue=DOI,catalogue_csv=CATALOG,readme=README,discovery_sectors=DISCOVERY,
                   heldout_sectors=HELDOUT,strata=STRATA,max_per_stratum=EACH,salt=SALT,
                   exclusions=sorted(EXCLUSIONS),min_repeat_windows=MIN_REPEAT_WINDOWS,
                   stress_gate="A positive production BLS status and at least 3 all-positive covered B windows at frozen A ephemeris, not final classification",
                   match_alias=[.5,1.,2.],match_relative_period_tolerance=.02,match_primary_phase_fraction=.8,
                   match_phase_days="max(0.04, published half-width days)",
                   independent_adjudicated_statistical_nulls=0,no_FAP_activated=True))
    plan_sha=sha(plan)
    fcsv=out/"tess-ebs-v1.0.csv"; rfile=out/"tess-ebs-readme.txt"
    download(CATALOG,fcsv);download(README,rfile)
    total,rows,parse_counts=parse(fcsv)
    idx={s:path_index(out,s) for s in (*DISCOVERY,*HELDOUT)}
    if any(len(z)<1000 for z in idx.values()):
        raise ValueError("One or more official archive indices were incomplete")
    sizes,chosen,selection_counts=selected(rows,idx)
    print("EB SELECTION DENOMINATORS",parse_counts,selection_counts,flush=True)
    if not chosen:
        raise ValueError("No frozen EB mechanism controls available; no FITS experiment executed")
    lock=out/"eb-roster-frozen.json"
    if sha(plan)!=plan_sha:
        raise ValueError("EB preregistration changed")
    write(lock,dict(plan_sha256=plan_sha,eligible_per_stratum=sizes,total_catalog_rows=total,parse_counts=parse_counts,selection_counts=selection_counts,
         selection=chosen,catalog_sha256=sha(fcsv),schema_sha256=sha(rfile),
         indexes={s:dict(url=INDEX.format(s),sha256=sha(out/"indexes"/f"s{s}.sh")) for s in idx}))
    lock_sha=sha(lock)
    print("EB ROSTER",total,sizes,[(o["tic"],o["A"],o["B"]) for o in chosen],flush=True)
    src=engine_slice(ENGINE.read_text())+(ROOT/"FapSelectiveOrbit.kt.in").read_text()
    with TemporaryDirectory() as td:
        k=Path(td)/"Project.kt";k.write_text(src)
        jar=Path(td)/"project.jar"
        subprocess.run([args.kotlinc,str(k),"-include-runtime","-d",str(jar)],check=True)
        def runA(o):
            if sha(lock)!=lock_sha or sha(plan)!=plan_sha:
                raise ValueError("Frozen EB roster drift")
            return discovery(jar,out,o)
        with ThreadPoolExecutor(max_workers=2) as pool:
            a=list(pool.map(runA,chosen))
        a_lock=out/"eb-A-discovery-frozen.json"
        write(a_lock,dict(roster_sha256=lock_sha,A_results=a))
        a_hash=sha(a_lock)
        def runB(pair):
            o,A=pair
            if sha(a_lock)!=a_hash or sha(lock)!=lock_sha or sha(plan)!=plan_sha:
                raise ValueError("EB physics/selection or A discovery drift")
            tic,s=o["tic"],o["B"]
            f,meta=materialize(out,tic,s)
            if f.name!=o["B_file"]:
                raise ValueError("Frozen B MAST product drift")
            catalog=replay_fixed(jar,f,tic,s,[o["period"],o["epoch_btjd"],o["width_hours"]],A["last_btjd"])
            pred=replay_fixed(jar,f,tic,s,A["projectable_ephemeris"],A["last_btjd"]) if A["projectable_ephemeris"] else None
            b=dict(tic=tic,mechanism="PUBLISHED_TESS_ECLIPSING_BINARY_SIGNAL",
                   disjoint_release_sector=True,statistical_null="NO_KNOWN_NONPLANETARY_SIGNAL_NOT_NOISE_ONLY",
                   A=A,B_source=meta,B_at_A_ephemeris=pred,B_at_published_ephemeris=catalog,
                   mechanism_match=mechanism_match(A["projectable_ephemeris"],pred,o))
            print("EB",tic,A["status"],"catalog covered/favorable",catalog["n_covered"],catalog["n_positive"],
                  "frozen A covered/favorable",None if pred is None else (pred["n_covered"],pred["n_positive"]),
                  "stress gate",bool(pred and pred["deliberately_simple_redetection_flag"]),
                  "primary match",b["mechanism_match"]["status"],flush=True)
            return b
        with ThreadPoolExecutor(max_workers=2) as pool:
            results=list(pool.map(runB,zip(chosen,a)))
    write(out/"eb-summary.json",dict(roster_sha256=lock_sha,A_lock_sha256=a_hash,
                   engine_sha256=sha(ENGINE),results=results,certified_FAP="UNAVAILABLE",
                   representative_false_planetary_acceptance_upper="UNAVAILABLE_NO_COMPLETE_CLASSIFIER_AND_SAMPLE",
                   independent_adjudicated_statistical_nulls=0,
                   catalog_reference_not_independent_of_discovery_A=True,
                   no_FAP_activated=True))
    print("EB TOTAL",len(results),"A positive",sum(r["A"]["status"]=="SIGNIFICANT_TRANSIT" for r in results),
          "passes low-level stress gate",sum(bool(r["B_at_A_ephemeris"] and
             r["B_at_A_ephemeris"]["deliberately_simple_redetection_flag"]) for r in results),flush=True)

class EbTests(unittest.TestCase):
    def test_selection_rejects_non_catalogued_A_and_non_unique_product(self):
        def row(tic,p,a): return dict(tic=tic,period=p,published_sectors=[a])
        rows={1:row(1,1,1),2:row(2,3,2),3:row(3,8,4),4:row(4,8,4)}
        index={s:{} for s in (*DISCOVERY,*HELDOUT)}
        index[1][1]={"a"}
        index[2][2]={"a"}
        index[27]={t:{"b"} for t in rows}
        index[39]={3:{"b1","b2"},4:{"b"}}
        index[4]={3:{"a","c"},4:{"a"}}
        sizes,chosen,counts=selected(rows,index)
        self.assertEqual(counts["matched_A_and_B_before_period_strata"],3)
        self.assertEqual(sizes,[1,1,1])
        self.assertEqual([(r["tic"],r["B"]) for r in chosen],[(1,27),(2,27),(4,27)])
    def test_frozen_ephemeris_geometry_domain(self):
        self.assertTrue(ephemeris_usable(3.,2000.,2.))
        self.assertFalse(ephemeris_usable(1.,2000.,4.))
        self.assertFalse(ephemeris_usable(1.,float("nan"),1.))

if __name__=="__main__":
    main()
