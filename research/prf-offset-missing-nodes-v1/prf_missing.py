"""Recover only two previously missing public official S20 +44 PRF nodes."""
import argparse,hashlib,json,math,os,pathlib,sys,tempfile,time
BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
sys.path.insert(0,str(ROOT/"research/prf-s17-s20-s25-custody-v1"))
import prf_recover as prior
prf=prior.prf
g=prior.g
CUSTODY=ROOT/"research/prf-original-custody-20261225"
GEOMETRY=ROOT/"research/prf-nominal-results-20261225/sector20-geometry.json"
CUSTODY_SHA="91abea625856c1f998e7d988f8bfeaa20e98793795f5560d177fa8fe8d7c2e4c"
GEOMETRY_SHA="7b54fde22a826d5c2dd2e01bb5cf7011edeb4c1086500d1cfea677f346d2a1be"
class Gate(Exception):pass
def need(x):
    if not x:raise Gate("EXACT_OFFSET_MODEL_REQUIREMENT_FAILED")
def model_plan():
    p=CUSTODY/"MODEL-CUSTODY.jsonl";need(prior.sha(p)==CUSTODY_SHA and prior.sha(GEOMETRY)==GEOMETRY_SHA)
    rec=[json.loads(line) for line in p.read_text().splitlines()]
    need(len(rec)==12 and len({r["filename"] for r in rec})==12)
    have={}
    for r in rec:
        f=CUSTODY/r["filename"];need(f.is_file() and not f.is_symlink() and f.stat().st_size==r["bytes"] and prior.sha(f)==r["sha256"])
        have[r["filename"]]=r
    geo=json.loads(GEOMETRY.read_text());need(geo["sector"]==20 and geo["camera"]==2 and geo["ccd"]==1)
    need(len(geo["nominal_xy"])==12 and [x["ordinal"] for x in geo["nominal_xy"]]==list(range(12)))
    plan={}
    for point in geo["nominal_xy"]:
        x=point["rawx"]+44;y=point["rawy"]
        cols=prior.bracket(prior.COLS,x);rows=prior.bracket(prior.ROWS,y);need(cols and rows)
        for row in rows:
            for col in cols:
                z=prior.model_key(2,1,row,col);plan[z["filename"]]=z
    need(len(plan)==4)
    missing={k:v for k,v in plan.items() if k not in have}
    expect={prior.model_key(2,1,row,1069)["filename"] for row in (1,513)}
    need(set(missing)==expect)
    return missing
def acquire(plan,out,work,deadline):
    c=dict(scope="EXACT_TWO_MISSING_PRF_NODES_ONLY",planned=len(plan),requests=0,retained=0,transfer_failure=0,
           validation_failure=0,unattempted=0,transport_stopped=False,lc_requests=0,source_requests=0,
           physical_bounds=0,fap=None,fpp=None,nfpp=None,outcome="PARTIAL_OR_UNAVAILABLE")
    for name,r in sorted(plan.items()):
        if c["transport_stopped"] or time.monotonic()>=deadline:
            c["unattempted"]+=1;continue
        src=work/name
        try:
            c["requests"]+=1
            try:prf.transfer(r,src)
            except Exception:
                c["transfer_failure"]+=1;c["transport_stopped"]=True;continue
            try:
                meta=prf.audit(src,r);prior.persist_model(src,r,meta,out);c["retained"]+=1
            except Exception:c["validation_failure"]+=1
        finally:
            if src.is_file():src.unlink()
    if c["retained"]==len(plan) and not c["transport_stopped"] and not c["validation_failure"] and not c["unattempted"]:
        c["outcome"]="TWO_OFFICIAL_MISSING_NODES_RETAINED"
    return c
def verify_exact(out):
    plan=model_plan()
    found={f.name for f in out.glob("*.fits")}
    need(found<=set(plan))
    return prior.verify_custody(out)
def live_guard():
    prev=g.BASE;g.BASE=BASE
    try:return g.live_guard()
    finally:g.BASE=prev
def main():
    parser=argparse.ArgumentParser();parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c={"outcome":"LOCAL_FAIL","physical_bounds":0,"fap":None,"fpp":None,"nfpp":None}
    try:
        live_guard();plan=model_plan()
        out=pathlib.Path(os.environ["RUNNER_TEMP"])/"prf-offset-missing-nodes-v1";out.mkdir(mode=0o700,exist_ok=False)
        with tempfile.TemporaryDirectory(dir=os.environ["RUNNER_TEMP"]) as d:c=acquire(plan,out,pathlib.Path(d),time.monotonic()+50)
    except Exception:pass
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"]=="TWO_OFFICIAL_MISSING_NODES_RETAINED" else 1
if __name__=="__main__":raise SystemExit(main())
