"""Bounded recovery of official S17/20/25 PRF model files only.
Original LC bytes used transiently for exact metadata, never emitted.
"""
import argparse,csv,hashlib,json,math,os,pathlib,re,ssl,sys,tempfile,time,urllib.request,urllib.error
import numpy as np
from astropy.wcs import WCS
from astropy.io.fits import Header
BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
P=ROOT/"research/calibration-prospective"
sys.path.insert(0,str(ROOT/"research/calibration-lc-aperture-v1"))
sys.path.insert(0,str(P/"prf-model-v1"))
sys.path.insert(0,str(ROOT/"research/public-gaia-source-proof-v1"))
import aperture_gate as ap
import prf_gate as prf
import public_gaia_proof as g
B=ROOT/"repair_audit/planet_hunter/hunter-sensitivity-20261222/fpp-stability"
ROWS=(1,513,1025,1536,2048)
COLS=(45,557,1069,1580,2092)
FIXED={103633434: (20,11),21744120:(25,9),366517337:(17,2)}
class Gate(Exception):pass
def need(x):
    if not x:raise Gate("RESEARCH_REQUIREMENT_FAILED")
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def pairs(values):
    need(values and all(len(v)==2 for v in values))
    r=set(tuple(v) for v in values);need(len(r)==len(values));return r

def exact_roster():
    rec=list(csv.DictReader((B/"receipts.tsv").open(),delimiter="\t"))
    freeze=list(csv.DictReader((B/"frozen.tsv").open(),delimiter="\t"))
    result=[]
    for tic,(sector,count) in FIXED.items():
        f=[x for x in freeze if int(x["tic"])==tic];need(len(f)==1 and int(f[0]["sectorA"])==sector)
        f=f[0];rr=[x for x in rec if x["filename"]==f["fileA"]];need(len(rr)==1)
        rr=rr[0];need(rr["status"]=="DOWNLOADED" and rr["sha_or_error"]==f["shaA"])
        fn=rr["filename"];chunks=f"{tic:016d}";sub="/".join(chunks[i:i+4] for i in range(0,16,4))
        need(re.fullmatch(r"tess\d{13}-s"+f"{sector:04d}"+r"-"+chunks+r"-\d{4}-s_lc\.fits",fn) is not None)
        url=f"https://archive.stsci.edu/missions/tess/tid/s{sector:04d}/{sub}/{fn}"
        need(rr["url"]==url and 0<int(rr["bytes"])<=2*1024*1024)
        result.append(dict(tic=tic,sector=sector,count=count,filename=fn,bytes=int(rr["bytes"]),sha256=rr["sha_or_error"],url=url,depth=float(f["depth"])))
    return result

def nominal_points(r):
    path=B/str(r["tic"])/"stars.csv"
    with path.open(newline="") as f:z=list(csv.DictReader(f))
    need(z and z[0]["ID"]==str(r["tic"]) and len({x["ID"] for x in z})==len(z))
    t=z[0];depth=float(t["tdepth"]);need(depth==r["depth"] and 0<depth<1)
    target_mag=float(t["Tmag"]);need(math.isfinite(target_mag))
    selected=[t]+[x for x in z[1:] if 10**(-.4*(float(x["Tmag"])-target_mag))>=depth]
    need(len(selected)==1+r["count"])
    xy=[(float(x["ra"]),float(x["dec"])) for x in selected]
    need(all(math.isfinite(a) and math.isfinite(b) and 0<=a<360 and -90<=b<=90 for a,b in xy))
    return xy

def raw_mask_check(r,res):
    with (B/str(r["tic"])/"aperture.tsv").open() as f:
        mask=pairs([tuple(map(int,x.split())) for x in f if x.strip()])
    actual=pairs(res["geometry"]["selected_physical_rawx_rawy"])
    need(mask==actual)

def bracket(nodes,x):
    if not math.isfinite(x) or not nodes[0]<=x<=nodes[-1]:return ()
    if x in nodes:return (int(x),)
    return next((a,b) for a,b in zip(nodes,nodes[1:]) if a<x<b)

def model_key(cam,ccd,row,col):
    need(type(cam) is int and type(ccd) is int and 1<=cam<=4 and 1<=ccd<=4 and row in ROWS and col in COLS)
    stamp="2019107181900"
    if (cam==1 and ccd>=2) or cam==2:stamp="2019107181901"
    if (cam==3 and ccd>=2) or cam==4:stamp="2019107181902"
    fn=f"tess{stamp}-prf-{cam}-{ccd}-row{row:04d}-col{col:04d}.fits"
    return dict(camera=cam,ccd=ccd,row=row,col=col,filename=fn,url=f"https://archive.stsci.edu/missions/tess/models/prf_fitsfiles/start_s0004/cam{cam}_ccd{ccd}/{fn}")

def plan(r,res):
    raw_mask_check(r,res)
    p=res["headers"][0];cam=int(p["CAMERA"]);ccd=int(p["CCD"])
    vals=res["geometry"]["wcs_declared"]
    h=Header()
    for k,v in vals.items():
        if not k.endswith("P"):h[k]=v
    for k,v in (("CTYPE1","RA---TAN"),("CTYPE2","DEC--TAN"),("CUNIT1","deg"),("CUNIT2","deg"),("RADESYS","ICRS"),("WCSAXES",2)):
        h[k]=v
    w=WCS(h)
    points=nominal_points(r)
    pix=w.all_world2pix(np.asarray(points),0)
    # Independent inverse projection of nominal catalogue coordinates, not
    # actual source uncertainty at observation epoch.
    back=w.all_pix2world(pix,0)
    need(np.all(np.isfinite(pix)) and np.all(np.isfinite(back)))
    dra=(back[:,0]-np.asarray(points)[:,0]+180)%360-180
    need(np.max(np.abs(dra))<=1e-8 and np.max(np.abs(back[:,1]-np.asarray(points)[:,1]))<=1e-8)
    origin=(vals["CRVAL1P"],vals["CRVAL2P"])
    physical=pix+np.asarray(origin)
    models={};planned=0
    for x,y in physical:
        # Physical RAWX already CCD column, not cropped FFI axis; no extra 44.
        # This is scoped nominal-prf grid lookup only, never actual membership.
        ii,jj=bracket(COLS,float(x)),bracket(ROWS,float(y))
        if not ii or not jj:continue
        planned+=1
        for row in jj:
            for col in ii:
                z=model_key(cam,ccd,row,col);models[z["filename"]]=z
    return models,planned

def transfer_lc(r,path,deadline):
    left=deadline-time.monotonic();need(left>0)
    req=urllib.request.Request(r["url"],headers={"Accept-Encoding":"identity","User-Agent":"SINTESYS-research-prf-custody/1"})
    op=urllib.request.build_opener(urllib.request.ProxyHandler({}),g.NoRedirect(),urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    with op.open(req,timeout=min(40.,left)) as response:
        need(response.status==200 and response.geturl()==r["url"] and response.headers.get("Content-Encoding","identity").lower()=="identity")
        length=response.headers.get("Content-Length")
        need(length is None or length==str(r["bytes"]))
        data=response.read(r["bytes"]+1);need(len(data)==r["bytes"] and hashlib.sha256(data).hexdigest()==r["sha256"])
    need(time.monotonic()<=deadline)
    with path.open("xb") as f:f.write(data)
def persist_model(src,r,meta,out):
    need(src.is_file() and not src.is_symlink() and src.stat().st_size==meta["bytes"] and sha(src)==meta["sha256"])
    name=r["filename"];need(re.fullmatch(r"tess\d{13}-prf-[1-4]-[1-4]-row\d{4}-col\d{4}\.fits",name))
    dest=out/name;need(not dest.exists())
    # rename same temporary volume; no overwrite, actual exact content.
    os.link(src,dest,follow_symlinks=False);need(sha(dest)==meta["sha256"])
    rec={"filename":name,"url":r["url"],"bytes":meta["bytes"],"sha256":meta["sha256"],
         "raw_checksum_pass":meta["check_pass"],"raw_checksum_missing":meta["check_missing"],
         "raw_datasum_pass":meta["data_pass"],"raw_datasum_missing":meta["data_missing"],
         "detector_header_both":meta["detector_header_both"]}

    try:
        # Keep incremental receipt; only validated content in artifact.
        receipt=out/(name+".receipt.json")
        with receipt.open("x") as f:
            f.write(json.dumps(rec,sort_keys=True,separators=(",",":"))+"\n");f.flush();os.fsync(f.fileno())
    except Exception:
        dest.unlink()
        if receipt.exists():receipt.unlink()
        raise

def verify_custody(out):
    files=sorted(out.glob("*.fits"));receipts=sorted(out.glob("*.receipt.json"))
    need(len(files)==len(receipts) and len(files)<=75)
    if not files:return 0
    rows=[]
    for f in files:
        p=out/(f.name+".receipt.json");need(p.is_file() and not p.is_symlink() and p.stat().st_size<=4096)
        r=json.loads(p.read_text())
        need(r["filename"]==f.name and f.is_file() and not f.is_symlink() and r["bytes"]==f.stat().st_size and r["sha256"]==sha(f))
        m=re.fullmatch(r"tess\d{13}-prf-([1-4])-([1-4])-row(\d{4})-col(\d{4})\.fits",f.name);need(m is not None)
        z=model_key(*map(int,m.groups()));need(z["filename"]==f.name and z["url"]==r["url"])
        rows.append(r)
    p=out/"MODEL-CUSTODY.jsonl"
    with p.open("x") as f:
        for r in rows:f.write(json.dumps(r,sort_keys=True,separators=(",",":"))+"\n")
        f.flush();os.fsync(f.fileno())
    return len(rows)
def live_guard():
    prev=g.BASE;g.BASE=BASE
    try:return g.live_guard()
    finally:g.BASE=prev
def counters():
    return {"scope":"NOMINAL_PRF_MODEL_CUSTODY_ONLY","lc_requests":0,"lc_unattempted":0,
            "lc_exact_metadata_mask_match":0,"lc_transport_failure":0,"lc_validation_failure":0,
            "candidate_nominal_positions_planned":0,"targets_and_candidates_planned":0,
            "model_files_planned":0,"model_requests":0,"model_unattempted":0,"models_retained":0,
            "model_failures":0,"model_transport_failure":0,"model_validation_failure":0,
            "field_failures":0,"transport_stop_stage":None,"deadline_reached":False,
            "source_identity_verified":False,"physical_bounds":0,"candidate_count":22,
            "fap":None,"fpp":None,"nfpp":None,"outcome":"LOCAL_FAIL"}
def acquire(c,out,work,deadline):
    plan_all={}
    roster=exact_roster()
    for r in roster:
        if c["transport_stop_stage"] is not None or time.monotonic()>=deadline:
            c["lc_unattempted"]+=1
            if time.monotonic()>=deadline:c["deadline_reached"]=True
            continue
        path=work/r["filename"]
        try:
            c["lc_requests"]+=1
            try:transfer_lc(r,path,deadline)
            except Exception:
                c["lc_transport_failure"]+=1;c["field_failures"]+=1;c["transport_stop_stage"]="LC"
                continue
            try:
                res=ap.audit(path,r);m,n=plan(r,res)
                c["lc_exact_metadata_mask_match"]+=1;c["targets_and_candidates_planned"]+=n
                if n==1+r["count"]:c["candidate_nominal_positions_planned"]+=r["count"]
                else:c["field_failures"]+=1
                plan_all.update(m)
            except Exception:
                c["lc_validation_failure"]+=1;c["field_failures"]+=1
        finally:
            if path.is_file():path.unlink()
    c["model_files_planned"]=len(plan_all);need(len(plan_all)<=75)
    for name,r in sorted(plan_all.items()):
        if c["transport_stop_stage"] is not None or time.monotonic()>=deadline:
            c["model_unattempted"]+=1
            if time.monotonic()>=deadline:c["deadline_reached"]=True
            continue
        src=work/name
        try:
            c["model_requests"]+=1
            try:prf.transfer(r,src)
            except Exception:
                c["model_transport_failure"]+=1;c["model_failures"]+=1;c["transport_stop_stage"]="MODEL"
                continue
            try:
                meta=prf.audit(src,r);persist_model(src,r,meta,out);c["models_retained"]+=1
            except Exception:
                c["model_validation_failure"]+=1;c["model_failures"]+=1
        finally:
            if src.is_file():src.unlink()
    c["outcome"]="NOMINAL_PRF_MODELS_RETAINED" if (
        c["field_failures"]==c["model_failures"]==c["lc_unattempted"]==c["model_unattempted"]==0 and
        c["transport_stop_stage"] is None and not c["deadline_reached"] and
        c["models_retained"]==c["model_files_planned"] and c["candidate_nominal_positions_planned"]==22
    ) else "PARTIAL_OR_UNAVAILABLE"

def main():
    parser=argparse.ArgumentParser();parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c=counters()
    try:
        live_guard()
        out=pathlib.Path(os.environ["RUNNER_TEMP"])/"prf-official-custody-v1"
        out.mkdir(mode=0o700,exist_ok=False)
        with tempfile.TemporaryDirectory(dir=os.environ["RUNNER_TEMP"]) as d:
            acquire(c,out,pathlib.Path(d),time.monotonic()+240)
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"]=="NOMINAL_PRF_MODELS_RETAINED" else 1
if __name__=="__main__":raise SystemExit(main())
