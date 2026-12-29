"""ESA count-first, sentinel-row metadata/candidate route.
Research-only fixed public fixture, revised because exact MAXREC metadata response overflowed.
Reuse pinned original transport, parser, strict schema/candidate/covariance and fixture proof.
"""
import argparse
import hashlib
import json
import math
import os
import pathlib
import re
import subprocess
import time

import public_gaia_proof as g

BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
class CountGate(Exception):
    def __init__(self,code):
        self.code=code if code in ("METADATA_COUNT_MISMATCH","METADATA_COUNT_INVALID") else "LOCAL_FAIL"
        super().__init__(self.code)
def count_need(ok,code):
    if not ok:raise CountGate(code)
def metadata_count_query():
    q=g.metadata_query()
    prefix="SELECT table_name,column_name,datatype,unit "
    g.need(q.startswith(prefix),"LOCAL_FAIL")
    return "SELECT COUNT(*) AS declaration_count "+q[len(prefix):]
def metadata_count(rows,fields):
    # COUNT rows are cardinalities, not astronomical IDs. Retain the exact
    # integer count; the original strict long ID gate is unchanged elsewhere.
    g.verify_fields(fields,{"declaration_count":"candidate_count"})
    count_need(len(rows)==1,"METADATA_COUNT_INVALID")
    n=rows[0]["declaration_count"]
    count_need(isinstance(n,int) and not isinstance(n,bool) and n>=0,"METADATA_COUNT_INVALID")
    return n

def counters():
    c=g.counters()
    c.update(scope="FIXED_PUBLIC_FIXTURE_DR2_DR3_COUNT_FIRST_SENTINEL",
             metadata_expected_fields=41,metadata_declaration_count=None,
             metadata_count_matches=False,metadata_rows_parsed=None,
             metadata_maxrec=None,bridge_count_maxrec=None,bridge_rows_maxrec=None,source_rows_maxrec=None,
             exact_public_fits_identity_pre_post_verified=False)
    return c

def conduct(c,deadline):
    # No source or target lookup before the exact metadata declaration count
    # and complete independently expected schema have passed.
    expected=sum(map(len,g.TABLES.values()))
    g.need(expected==41,"LOCAL_FAIL")
    rows,fields=g.tap(metadata_count_query(),("declaration_count",),2,deadline,c)
    n=metadata_count(rows,fields)
    c["metadata_declaration_count"]=n
    c["metadata_count_matches"]=(n==expected)
    count_need(n==expected,"METADATA_COUNT_MISMATCH")
    c["metadata_maxrec"]=n+1
    rows,fields=g.tap(g.metadata_query(),("table_name","column_name","datatype","unit"),n+1,deadline,c)
    c["metadata_rows_parsed"]=len(rows)
    g.need(all(fields[k].get("datatype") in ("char","unicodeChar") for k in fields),"TAP_DATATYPE")
    g.metadata(rows)
    c["metadata_fields_verified"]=expected

    # Only after the schema gate: original fixed public TIC exact request.
    req={"service":"Mast.Catalogs.Filtered.Tic","format":"json","pagesize":500,"page":1,
         "params":{"columns":"ID,version,GAIA,ra,dec,pmRA,pmDEC,contratio,disposition,Tmag",
                   "filters":[{"paramName":"ID","values":[g.TIC]}]}}
    dr2,warning=g.tic_reference(g.post(g.MAST,{"request":json.dumps(req,separators=(",",":"))},
        ("application/json","text/json"),deadline,c))
    c["public_tic_identity_verified"]=True;c["tic_duplicate_or_split_warning"]=warning
    base=" FROM gaiadr2.gaia_source AS d LEFT OUTER JOIN gaiadr3.dr2_neighbourhood AS n ON n.dr2_source_id=d.source_id WHERE d.source_id="+str(dr2)
    c["bridge_count_maxrec"]=2
    rows,fields=g.tap("SELECT d.source_id AS dr2_source_id,COUNT(n.dr3_source_id) AS candidate_count"+base+" GROUP BY d.source_id",
        ("dr2_source_id","candidate_count"),2,deadline,c)
    count=g.count_result(rows,fields,dr2)
    c["bridge_rows_maxrec"]=max(1,count)+1
    rows,fields=g.tap("SELECT d.source_id AS dr2_source_id,n.dr3_source_id,n.angular_distance,n.magnitude_difference,n.proper_motion_propagation,"
        "d.ra AS dr2_ra,d.dec AS dr2_dec,d.ref_epoch AS dr2_ref_epoch,d.phot_g_mean_mag AS dr2_phot_g_mean_mag"+base,
        g.BRIDGE_NAMES,max(1,count)+1,deadline,c)
    bridge=g.bridge_result(rows,fields,dr2,count);c["bridge_complete"]=True;c["candidate_count"]=count
    if not bridge:raise g.Gate("NO_CATALOGUE_LINK")
    ids=sorted(g.exact_long(r["dr3_source_id"]) for r in bridge)
    c["source_rows_maxrec"]=len(ids)+1
    rows,fields=g.tap("SELECT "+",".join(g.SOURCE)+" FROM gaiadr3.gaia_source WHERE source_id IN ("+",".join(map(str,ids))+")",
        g.SOURCE,len(ids)+1,deadline,c)
    sources=g.source_result(rows,fields,bridge);c["source_rows_verified"]=len(sources)
    diffs=[]
    for r in bridge:
        s=sources[g.exact_long(r["dr3_source_id"])]
        c["formal_5d_covariance_valid"]+=int(g.covariance_valid(s))
        c["rv_value_and_error_present"]+=int(g.finite(s["radial_velocity"]) and g.finite(s["radial_velocity_error"]) and s["radial_velocity_error"]>0)
        d=g.relation_delta_mas(r,s)
        if d is not None and math.isfinite(d):diffs.append(abs(d))
    c["linear_epoch_relation_diagnostics"]=len(diffs)
    c["linear_epoch_max_abs_difference_mas"]=max(diffs) if diffs else None
    c["outcome"]="CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE" if c["formal_5d_covariance_valid"]==count else "CANDIDATE_ROWS_COMPLETE_COVARIANCE_UNRESOLVED"

def sha_file(p):
    g.need(p.is_file() and not p.is_symlink(),"LOCAL_FAIL")
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def git(*args):
    x=subprocess.run(["git",*args],cwd=ROOT,capture_output=True,timeout=10)
    g.need(x.returncode==0,"LOCAL_FAIL");return x.stdout
def live_guard():
    g.need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective"
         and os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals"
         and os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    marker=BASE/"LIVE-ONCE-COUNT.json"
    g.need(marker.is_file() and not marker.is_symlink(),"LOCAL_FAIL")
    z=json.loads(marker.read_text())
    g.need(set(z)=={"synthetic_sha","synthetic_run_id","synthetic_workflow_id","manifest_sha256"},"LOCAL_FAIL")
    p=z["synthetic_sha"];h=os.environ["GITHUB_SHA"]
    g.need(re.fullmatch(r"[a-f0-9]{40}",p) and re.fullmatch(r"[a-f0-9]{40}",h) and p!=h
         and type(z["synthetic_run_id"]) is int and z["synthetic_run_id"]>0
         and type(z["synthetic_workflow_id"]) is int and z["synthetic_workflow_id"]>0
         and z["manifest_sha256"]==sha_file(BASE/"SHA256SUMS.txt"),"LOCAL_FAIL")
    event=json.loads(pathlib.Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    g.need(event["before"]==p and event["after"]==h and event["ref"]==os.environ["GITHUB_REF"]
         and not event.get("forced",True) and len(event["commits"])==1 and event["commits"][0]["id"]==h,"LOCAL_FAIL")
    g.need(git("rev-parse","HEAD").decode().strip()==h,"LOCAL_FAIL")
    parents=[line[7:] for line in git("cat-file","-p",h).split(b"\n\n",1)[0].splitlines() if line.startswith(b"parent ")]
    g.need(parents==[p.encode("ascii")],"LOCAL_FAIL")
    trigger=str(marker.relative_to(ROOT))
    g.need(git("diff","--name-status","--no-renames",p,h,"--").decode().splitlines()==["A\t"+trigger],"LOCAL_FAIL")
    return z

def main():
    p=argparse.ArgumentParser();p.add_argument("--live",action="store_true",required=True);p.parse_args()
    c=counters()
    try:
        live_guard()
        g.fixture_proof()
        try:conduct(c,time.monotonic()+300)
        finally:
            g.fixture_proof();c["exact_public_fits_identity_pre_post_verified"]=True
    except (g.Gate,CountGate) as e:c["outcome"]=e.code
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"] in ("CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE","CANDIDATE_ROWS_COMPLETE_COVARIANCE_UNRESOLVED") else 1
if __name__=="__main__":raise SystemExit(main())
