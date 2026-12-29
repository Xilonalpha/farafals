"""External TESS geometry-matched controls; offline stress test, no FAP."""
import argparse
import ast
from concurrent.futures import ThreadPoolExecutor
import math
from pathlib import Path
import statistics
import subprocess
from tempfile import TemporaryDirectory
import unittest

from astropy.io.fits import getheader
import numpy as np
from fap_invariance import ENGINE, contrasts, engine_slice, execute, sha, write
from fap_multisector import PLAN, SEPARATION_DAYS, separated_groups
from fap_noise_inputs import download
from fap_selective import path_index, materialize, FAMILY, WASP

SECTORS=(64,69,97,98)
ROSTER="https://tess.mit.edu/public/target_lists/2m/all_targets_S{:03d}_v1.txt"
EXCLUDE={WASP, 233535182, 167418703, *(item[0] for item in FAMILY)}
MATCH_LIMIT=6
MIN_SECTORS=2
MAX_DIST=3.0
MAX_MAG=1.5
MIN_PAIR_DIST=.10

def read_roster(p):
    rows={}
    for line in p.read_text(encoding="utf-8-sig").splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        tic,cam,ccd,mag,ra,dec=line.split()
        row=(int(cam),int(ccd),float(mag),float(ra),float(dec))
        if not (1<=row[0]<=4 and 1<=row[1]<=4 and all(math.isfinite(z) for z in row)
                and 0<=row[3]<=360 and -90<=row[4]<=90):
            raise ValueError(f"Bad roster row: {p.name}")
        if int(tic) in rows and rows[int(tic)]!=row:
            raise ValueError(f"Conflicting TIC: {p.name}")
        rows[int(tic)]=row
    if len(rows)<1000 or WASP not in rows:
        raise ValueError(f"Incomplete mission roster: {p.name}")
    return rows

def distance(a,b):
    # Haversine separation in degrees; RA wrap handled by sine.
    _,_,_,ra1,d1=a
    _,_,_,ra2,d2=b
    x,y,z=map(math.radians,(d1,d2,ra1-ra2))
    t=math.sin((y-x)/2)**2+math.cos(x)*math.cos(y)*math.sin(z/2)**2
    return math.degrees(2*math.asin(math.sqrt(min(1.,max(0.,t)))))

def select(rosters,indexes):
    matches={}
    for s,roster in sorted(rosters.items()):
        ref=roster[WASP]
        for tic,row in roster.items():
            if tic in EXCLUDE or row[:2]!=ref[:2] or len(indexes[s].get(tic,()))!=1:
                continue
            d=distance(row,ref)
            m=abs(row[2]-ref[2])
            if MIN_PAIR_DIST<=d<=MAX_DIST and m<=MAX_MAG:
                product=next(iter(indexes[s][tic]))
                matches.setdefault(tic,[]).append(dict(sector=s,geometry=row,
                    separation_deg=d,delta_tmag=m,product=product,reference_geometry=ref))
    ranking=sorted((dict(tic=tic,sectors=rows) for tic,rows in matches.items()
                    if len(rows)>=MIN_SECTORS),
                    key=lambda x:(-len(x["sectors"]),
                         sum(r["separation_deg"]+r["delta_tmag"] for r in x["sectors"])/len(x["sectors"]),x["tic"]))
    selected=[]
    for row in ranking:
        row["selected"]=len(selected)<MATCH_LIMIT and all(
            distance(row["sectors"][0]["geometry"],other["sectors"][0]["geometry"])>=MIN_PAIR_DIST
            for other in selected)
        if row["selected"]:
            selected.append(row)
    return ranking,selected

def replay(job, jar, out, spec):
    tic,row=job
    s=row["sector"]
    try:
        f,meta=materialize(out,tic,s)
        h=getheader(f,0)
        if h["CAMERA"]!=row["geometry"][0] or h["CCD"]!=row["geometry"][1] or f.name!=row["product"]:
            raise ValueError("Frozen product/header camera or CCD mismatch")
        obs=execute(jar,f,tic,s,out,"EXTERNAL-GEOMETRY")
    except (OSError,ValueError,KeyError,subprocess.CalledProcessError) as err:
        return dict(tic=tic,sector=s,status="FITS_REPLAY_UNAVAILABLE",detail=str(err))
    base=float(statistics.median(obs[1]))
    if not np.isfinite(base) or base<=0:
        return dict(tic=tic,sector=s,source=meta,status="NONPOSITIVE_OR_NONFINITE_NORMALIZATION")
    try:
        _,_,y,H,start,end,n=contrasts([obs],spec)
    except ValueError as exc:
        prefix="unusable or overlapping events: "
        if not str(exc).startswith(prefix):
            raise
        events=ast.literal_eval(str(exc)[len(prefix):])
        if len(events)>=2:
            raise
        return dict(tic=tic,sector=s,source=meta,status="INSUFFICIENT_COVERED_EVENTS",cycles=events)
    v=(H@y)*(1e6/base)
    if not np.isfinite(v).all():
        raise ValueError("Nonfinite contrast")
    return dict(tic=tic,sector=s,status="EXPLORATORY_NOT_NULL",source=meta,
                detector=dict(camera=int(h["CAMERA"]),ccd=int(h["CCD"])),
                cycles=n,depths_ppm=v.tolist(),sector_mean_depth_ppm=float(v.mean()),
                support_start_btjd=float(start[0]),support_end_btjd=float(end[-1]),
                sector_median_flux=base)

def main(argv=None):
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("out",type=Path)
    cli.add_argument("--kotlinc",default="kotlinc")
    args=cli.parse_args(argv)
    out=args.out.resolve()
    for part in ("fits","indexes","rosters"):
        (out/part).mkdir(parents=True,exist_ok=True)
    spec={k:PLAN["known_positive"][k] for k in ("period","epoch","hours","epoch_sigma","p_sigma")}
    prereg=out/"external-control-preregistration.json"
    write(prereg,dict(sectors=SECTORS,roster_template=ROSTER,cadence_seconds=120,
        max_stars=MATCH_LIMIT,min_matched_sectors=MIN_SECTORS,excluded_tics=sorted(EXCLUDE),
        max_wasp_distance_deg=MAX_DIST,max_abs_delta_tmag=MAX_MAG,min_pair_distance_deg=MIN_PAIR_DIST,
        match_rank="More matched sectors, then mean separation_deg + abs(delta_tmag), then TIC ascending",
        geometry_requires_same_camera_ccd_and_unique_official_SPOC_LC=True,
        numerator_ephemeris_only_transferred_from_known_positive=spec,
        selection_uses_no_photometry=True,descriptive_separation_days=SEPARATION_DAYS,
        no_FAP_activated=True))
    prereg_hash=sha(prereg)
    rosters={};indexes={};meta=[]
    for s in SECTORS:
        path=out/"rosters"/f"s{s}.txt"
        if not path.exists():
            download(ROSTER.format(s),path)
        rosters[s]=read_roster(path)
        indexes[s]=path_index(out,s)
        meta.append(dict(sector=s,url=ROSTER.format(s),roster_sha256=sha(path),
                         roster_size=len(rosters[s]),index_sha256=sha(out/"indexes"/f"s{s}.sh")))
    ranked,chosen=select(rosters,indexes)
    freeze=out/"external-control-frozen-roster.json"
    if sha(prereg)!=prereg_hash:
        raise ValueError("Preregistration drift")
    write(freeze,dict(preregistration_sha256=prereg_hash,metadata=meta,ranking=ranked,selected=chosen,
                      recorded_before_fits=True))
    locked=sha(freeze)
    print("FROZEN EXTERNAL CONTROLS",locked,
          [(r["tic"],[s["sector"] for s in r["sectors"]]) for r in chosen],flush=True)
    source=engine_slice(ENGINE.read_text())+(Path(__file__).parent/"FapInvarianceProjection.kt.in").read_text()
    with TemporaryDirectory() as td:
        src=Path(td)/"Project.kt"
        src.write_text(source)
        jar=Path(td)/"project.jar"
        subprocess.run([args.kotlinc,str(src),"-include-runtime","-d",str(jar)],check=True)
        def run(job):
            if sha(freeze)!=locked or sha(prereg)!=prereg_hash:
                raise ValueError("External control freeze changed")
            return replay(job,jar,out,spec)
        jobs=[(r["tic"],s) for r in chosen for s in r["sectors"]]
        with ThreadPoolExecutor(max_workers=4) as pool:
            rows=list(pool.map(run,jobs))
    results=[]
    for r in chosen:
        sector_rows=[row for row in rows if row["tic"]==r["tic"]]
        valid=[row for row in sector_rows if row["status"]=="EXPLORATORY_NOT_NULL"]
        groupings=[]
        for gap in SEPARATION_DAYS:
            g=separated_groups(valid,gap)
            groupings.append(dict(min_gap_days=gap,num_groups=len(g),groups=g,
                strictly_favorable=sum(row["equal_sector_score_sum"]>0 for row in g)))
        results.append(dict(tic=r["tic"],rows=sector_rows,groups=groupings,
                            declared_null_membership="NOT_ESTABLISHED"))
        print("EXTERNAL",r["tic"],"retained",len(valid),"/",len(sector_rows),
              [(g["min_gap_days"],g["num_groups"],g["strictly_favorable"]) for g in groupings],flush=True)
    prefix_tables=[]
    for i,gap in enumerate(SEPARATION_DAYS):
        seqs=[[g["equal_sector_score_sum"]>0 for g in r["groups"][i]["groups"]] for r in results]
        counts=[dict(prefix_position=j+1, eligible_tracks=sum(len(s)>j for s in seqs),
                     at_risk_all_preceding_favorable=sum(len(s)>j and all(s[:j]) for s in seqs),
                     favorable_prefix=sum(len(s)>j and all(s[:j+1]) for s in seqs),
                     independent_adjudicated_denominator=0)
                for j in range(max(map(len,seqs),default=0))]
        prefix_tables.append(dict(min_gap_days=gap,rows=counts))
        print("EXTERNAL PREFIX",gap,counts,flush=True)
    write(out/"external-control-summary.json",dict(roster_sha256=locked,engine_sha256=sha(ENGINE),
        exploratory_prefix_tables=prefix_tables,independent_adjudicated_denominator=0,
        results=results,certified_FAP="UNAVAILABLE",no_FAP_activated=True,
        replayed_star_sectors=sum(row["status"]=="EXPLORATORY_NOT_NULL" for row in rows),
        shared_instruments_and_sky_not_independent=True,
        known_instrumental_or_astro_false_positive="NOT_INCLUDED_NO_ADJUDICATED_MATCH",
        normalization="sector median flux; descriptive only, not the earlier frozen-training normalization"))

class GeometryTests(unittest.TestCase):
    def test_wrap_and_pole(self):
        self.assertAlmostEqual(distance((4,1,1,359.9,0),(4,1,1,.1,0)),.2)
        self.assertLess(distance((4,1,1,0,90),(4,1,1,180,90)),1e-10)
    def test_ranking_caps_and_matching(self):
        ref=(4,2,10.,0.,0.)
        rows={WASP:ref,1:(4,2,10.,.15,0),2:(4,2,10.,.3,0),
            3:(4,3,10.,.2,0),4:(4,2,12.,.2,0),233535182:(4,2,10.,.2,0)}
        rosters={64:rows,69:rows,97:rows}
        idx={s:{t:{"x.fits"} for t in rows} for s in rosters}
        idx[64][1]={"a.fits","b.fits"}
        ranking,chosen=select(rosters,idx)
        self.assertEqual([x["tic"] for x in ranking],[2,1])
        self.assertEqual([x["tic"] for x in chosen],[2,1])
        self.assertEqual([s["sector"] for s in chosen[1]["sectors"]],[69,97])

if __name__=="__main__":
    main()
