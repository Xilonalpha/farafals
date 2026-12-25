"""Conditional finite-stamp PRF response only. No astrophysical exclusion or probability."""
import argparse,csv,hashlib,json,math,os,pathlib,re,sys,tempfile,time
import numpy as np
from astropy.wcs import WCS
from astropy.io.fits import Header
BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
sys.path.insert(0,str(ROOT/"research/prf-s17-s20-s25-custody-v1"))
import prf_recover as prior
ap=prior.ap
prf=prior.prf
g=prior.g
CUSTODY=ROOT/"research/prf-original-custody-20261225"
MANIFEST_SHA="91abea625856c1f998e7d988f8bfeaa20e98793795f5560d177fa8fe8d7c2e4c"
class Gate(Exception):pass
def need(x):
    if not x:raise Gate("NOMINAL_PRF_REQUIREMENT_FAILED")
def model_inventory():
    p=CUSTODY/"MODEL-CUSTODY.jsonl";need(prior.sha(p)==MANIFEST_SHA)
    rows=[json.loads(line) for line in p.read_text().splitlines()]
    need(len(rows)==12 and len({r["filename"] for r in rows})==12)
    need({f.name for f in CUSTODY.glob("*.fits")}=={r["filename"] for r in rows})
    result={}
    for r in rows:
        f=CUSTODY/r["filename"];need(f.is_file() and not f.is_symlink() and f.stat().st_size==r["bytes"] and prior.sha(f)==r["sha256"])
        m=re.fullmatch(r"tess\d{13}-prf-([1-4])-([1-4])-row(\d{4})-col(\d{4})\.fits",f.name);need(m is not None)
        z=prior.model_key(*map(int,m.groups()));need(z["filename"]==f.name and z["url"]==r["url"])
        a=prf.audit(f,z)
        need(a["sha256"]==r["sha256"])
        result[f.name]=(a["model"],a["uncertainty"],r["sha256"])
    return result

def field_geometry(r,res):
    prior.raw_mask_check(r,res)
    vals=res["geometry"]["wcs_declared"]
    h=Header()
    for k,v in vals.items():
        if not k.endswith("P"):h[k]=v
    for k,v in (("CTYPE1","RA---TAN"),("CTYPE2","DEC--TAN"),("CUNIT1","deg"),("CUNIT2","deg"),("RADESYS","ICRS"),("WCSAXES",2)):
        h[k]=v
    points=prior.nominal_points(r)
    w=WCS(h)
    pix=w.all_world2pix(np.asarray(points),0)
    back=w.all_pix2world(pix,0)
    need(np.all(np.isfinite(pix)) and np.all(np.isfinite(back)))
    dra=(back[:,0]-np.asarray(points)[:,0]+180)%360-180
    need(np.max(np.abs(dra))<=1e-8 and np.max(np.abs(back[:,1]-np.asarray(points)[:,1]))<=1e-8)
    xy=pix+np.asarray([vals["CRVAL1P"],vals["CRVAL2P"]])
    p=res["headers"][0]
    cam=int(p["CAMERA"]);ccd=int(p["CCD"])
    planned,n=prior.plan(r,res)
    need(n==len(points)==1+r["count"])
    mask=list(res["geometry"]["selected_physical_rawx_rawy"])
    # These are already public historical fields. The receipt persists exact
    # LC/header integrity and nominal projected coordinates by ordinal, not TIC
    # aliases or actual source positions at an observational epoch.
    folder=prior.B/str(r["tic"])
    return dict(schema="PUBLIC_NOMINAL_LC_GEOMETRY_V1",sector=r["sector"],camera=cam,ccd=ccd,
        lc_sha256=res["source_sha256"],header_sha256=res["header_sha256"],
        time_declared_btjd=[res["declared_btjd_start"],res["declared_btjd_stop"]],
        wcs_declared=vals,wcs_cards={k:v for k,v in res["headers"][2].items() if k in vals or k in ("RADESYS","CTYPE1","CTYPE2","CUNIT1","CUNIT2","WCSNAMEP","WCSAXES","WCSAXESP","CTYPE1P","CTYPE2P","CUNIT1P","CUNIT2P")},
        mask=mask,stars_sha256=prior.sha(folder/"stars.csv"),
        archived_mask_sha256=prior.sha(folder/"aperture.tsv"),
        planned_models=sorted(planned),
        nominal_xy=[{"ordinal":i,"rawx":float(x),"rawy":float(y)} for i,(x,y) in enumerate(xy)],
        source_identity_verified=False,actual_epoch_covariance_verified=False,physical_bounds_verified=False)

def candidates(r):
    with (prior.B/str(r["tic"])/"stars.csv").open(newline="") as f:z=list(csv.DictReader(f))
    need(z and z[0]["ID"]==str(r["tic"]))
    t=z[0];depth=float(t["tdepth"]);mag=float(t["Tmag"]);ft=float(t["fluxratio"])
    need(depth==r["depth"] and 0<depth<1 and 0<ft<=1)
    selected=[(1.,ft)]
    for v in z[1:]:
        rr=10**(-.4*(float(v["Tmag"])-mag))
        if rr>=depth:selected.append((rr,float(v["fluxratio"])))
    need(len(selected)==1+r["count"] and all(math.isfinite(a) and math.isfinite(b) and a>0 and b>=0 for a,b in selected))
    return selected,depth

def weights(nodes,x):
    q=prior.bracket(nodes,x);need(q)
    if len(q)==1:return [(q[0],1.)]
    a,b=q;t=(x-a)/(b-a);need(0<=t<=1)
    return [(a,1-t),(b,t)]

def field_planes(cam,ccd,x,y,inventory):
    terms=[]
    for row,wr in weights(prior.ROWS,y):
        for col,wc in weights(prior.COLS,x):
            z=prior.model_key(cam,ccd,row,col);need(z["filename"] in inventory)
            a,u,digest=inventory[z["filename"]]
            need(a.shape==u.shape==(81,13,13) and np.all(np.isfinite(a)) and np.all(np.isfinite(u)) and np.all(a>=0) and np.all(u>=0))
            terms.append((wr*wc,a,u,z["filename"],digest))
    m=sum(w*a for w,a,_,_,_ in terms)
    # Tabulated uncertainty is not a calibrated bound. The weighted absolute
    # uncertainty here defines ONLY an illustrative per-pixel perturbation box.
    u=sum(w*b for w,_,b,_,_ in terms)
    need(m.shape==u.shape==(81,13,13) and np.all(np.isfinite(m)) and np.all(np.isfinite(u)) and np.all(m>=0) and np.all(u>=0))
    return m,u,[(fn,digest) for _,_,_,fn,digest in terms]

def mask_index(mask,center_x,center_y):
    return np.array([[(center_x+i-6,center_y+j-6) in mask for i in range(13)] for j in range(13)],dtype=bool)
def centers(v):
    lo=math.floor(v);frac=v-lo
    # Include both discrete stamp alignments at exact half-pixel tie.
    if frac==.5:return (lo,lo+1)
    return (math.floor(v+.5),)

def envelope(m,u,mask,x,y):
    mask=set(map(tuple,mask));need(mask)
    nominal=[];lowest=[];highest=[];missing=0
    for cx in centers(x):
        for cy in centers(y):
            select=mask_index(mask,cx,cy)
            for a,b in zip(m,u):
                total=float(np.sum(a));need(math.isfinite(total) and total>0)
                A=float(np.sum(a[select]));B=float(np.sum(a[~select]))
                need(math.isclose(A+B,total,rel_tol=1e-12,abs_tol=0.0))
                nominal.append(A/total)
                # Independent slow direct index oracle for exact mask/edges:
                direct=math.fsum(float(a[j,i]) for j in range(13) for i in range(13) if (cx+i-6,cy+j-6) in mask)
                need(math.isclose(direct,A,rel_tol=1e-12,abs_tol=1e-15))
                lower=np.maximum(a-b,0);upper=a+b
                al,ah=float(np.sum(lower[select])),float(np.sum(upper[select]))
                bl,bh=float(np.sum(lower[~select])),float(np.sum(upper[~select]))
                lo_d=al+bh;hi_d=ah+bl
                if lo_d<=0 or hi_d<=0:
                    missing+=1;continue
                l=al/lo_d;h=ah/hi_d
                need(0<=l<=nominal[-1]+1e-12 and nominal[-1]<=h+1e-12 and h<=1)
                lowest.append(l);highest.append(h)
    need(len(nominal)>=81 and all(0<=v<=1 for v in nominal))
    return dict(in_stamp_min=min(nominal),in_stamp_max=max(nominal),discrete_samples=len(nominal),
        illustrative_error_box_min=min(lowest) if not missing else None,
        illustrative_error_box_max=max(highest) if not missing else None,error_box_missing=missing)

def relative_capacity(neighbor,target,rr,depth,k1,k2):
    a,b=neighbor[k1],neighbor[k2];c,d=target[k1],target[k2]
    if any(v is None for v in (a,b,c,d)) or d<=0:return [None,None]
    low=rr/depth*a/d
    high=rr/depth*b/c if c>0 else None
    need(math.isfinite(low) and (high is None or math.isfinite(high)))
    return [low,high]

def evaluate(r,geo,inventory):
    ratios,depth=candidates(r);points=geo["nominal_xy"];need(len(points)==len(ratios))
    masks=geo["mask"];cam,ccd=geo["camera"],geo["ccd"]
    by=[];used=set()
    for x in points:
        a,u,refs=field_planes(cam,ccd,x["rawx"],x["rawy"],inventory)
        used.update(name for name,_ in refs)
        e=envelope(a,u,masks,x["rawx"],x["rawy"])
        e["ordinal"]=x["ordinal"];e["model_receipts"]=refs;by.append(e)
    need(sorted(used)==geo["planned_models"])
    t=by[0];ft=ratios[0][1]
    result=[]
    for a,(ratio,f) in zip(by[1:],ratios[1:]):
        cap=relative_capacity(a,t,ratio,depth,"in_stamp_min","in_stamp_max")
        err=relative_capacity(a,t,ratio,depth,"illustrative_error_box_min","illustrative_error_box_max")
        result.append(dict(**a,archived_gaussian_capacity=f/(ft*depth),nominal_discrete_model_capacity=cap,
                           illustrative_error_box_capacity=err,physical_decision="UNRESOLVED"))
    return dict(schema="CONDITIONAL_FINITE_STAMP_DISCRETE_PHASE_ENVELOPE_V1",sector=r["sector"],
        target_envelope=t,neighbors=result,physical_bounds=0,fap=None,fpp=None,nfpp=None)

def publish_record(out,name,obj):
    data=(json.dumps(obj,sort_keys=True,allow_nan=False,separators=(",",":"))+"\n").encode()
    need(len(data)<=128*1024 and re.fullmatch(r"sector\d{2}-(geometry|results)\.json",name))
    p=out/name;q=out/("."+name+".partial")
    with q.open("xb") as f:f.write(data);f.flush();os.fsync(f.fileno())
    try:os.link(q,p,follow_symlinks=False)
    finally:q.unlink()
    need(p.read_bytes()==data)
def verify_records(out):
    by_sector={r["sector"]:r for r in prior.exact_roster()};manifest=[]
    for sector,r in by_sector.items():
        p=out/f"sector{sector:02d}-geometry.json";q=out/f"sector{sector:02d}-results.json"
        if not p.exists():
            need(not q.exists());continue
        need(p.is_file() and not p.is_symlink() and p.stat().st_size<=128*1024)
        geo=g.json_data(p.read_bytes())
        need(geo["schema"]=="PUBLIC_NOMINAL_LC_GEOMETRY_V1" and geo["sector"]==sector and geo["lc_sha256"]==r["sha256"])
        need(len(geo["nominal_xy"])==1+r["count"] and [v["ordinal"] for v in geo["nominal_xy"]]==list(range(1+r["count"])))
        need(geo["source_identity_verified"] is False and geo["actual_epoch_covariance_verified"] is False and geo["physical_bounds_verified"] is False)
        need(geo["stars_sha256"]==prior.sha(prior.B/str(r["tic"])/"stars.csv") and geo["archived_mask_sha256"]==prior.sha(prior.B/str(r["tic"])/"aperture.tsv"))
        prior.raw_mask_check(r,{"geometry":{"selected_physical_rawx_rawy":geo["mask"]}})
        manifest.append({"filename":p.name,"bytes":p.stat().st_size,"sha256":prior.sha(p)})
        if q.exists():
            need(q.is_file() and not q.is_symlink() and q.stat().st_size<=128*1024)
            x=g.json_data(q.read_bytes())
            need(x["schema"]=="CONDITIONAL_FINITE_STAMP_DISCRETE_PHASE_ENVELOPE_V1" and x["sector"]==sector and x["physical_bounds"]==0 and all(x[k] is None for k in ("fap","fpp","nfpp")))
            need(len(x["neighbors"])==r["count"] and [v["ordinal"] for v in x["neighbors"]]==list(range(1,1+r["count"])) and all(v["physical_decision"]=="UNRESOLVED" for v in x["neighbors"]))
            manifest.append({"filename":q.name,"bytes":q.stat().st_size,"sha256":prior.sha(q)})
    if manifest:
        p=out/"RECEIPT-SHA256.jsonl"
        with p.open("x") as f:
            for v in manifest:f.write(json.dumps(v,sort_keys=True,separators=(",",":"))+"\n")
            f.flush();os.fsync(f.fileno())
    return len(manifest)
def live_guard():
    prev=g.BASE;g.BASE=BASE
    try:return g.live_guard()
    finally:g.BASE=prev
def counters():
    return {"scope":"NOMINAL_DISCRETE_FINITE_STAMP_ENVELOPE","lc_requests":0,"lc_unattempted":0,"field_metadata":0,
        "field_evaluations":0,"neighbors_evaluated":0,"nominal_capacity_possible":0,"error_box_capacity_possible":0,
        "nominal_capacity_unavailable":0,"error_box_capacity_unavailable":0,"field_failures":0,
        "transport_stopped":False,"physical_bounds":0,"unresolved_sources":22,"fap":None,"fpp":None,"nfpp":None,"outcome":"LOCAL_FAIL"}
def acquire(c,inventory,out,work,deadline):
    for r in prior.exact_roster():
        if c["transport_stopped"] or time.monotonic()>=deadline:
            c["lc_unattempted"]+=1;continue
        path=work/r["filename"]
        try:
            c["lc_requests"]+=1
            try:prior.transfer_lc(r,path,deadline)
            except Exception:
                c["transport_stopped"]=True;c["field_failures"]+=1;continue
            try:
                res=ap.audit(path,r);geo=field_geometry(r,res)
                publish_record(out,f'sector{r["sector"]:02d}-geometry.json',geo)
                c["field_metadata"]+=1
                result=evaluate(r,geo,inventory)
                publish_record(out,f'sector{r["sector"]:02d}-results.json',result)
                c["field_evaluations"]+=1;c["neighbors_evaluated"]+=len(result["neighbors"])
                for v in result["neighbors"]:
                    for k,metric in (("nominal","nominal_discrete_model_capacity"),("error_box","illustrative_error_box_capacity")):
                        lo,hi=v[metric]
                        if lo is None or hi is None:c[k+"_capacity_unavailable"]+=1
                        elif hi>=1:c[k+"_capacity_possible"]+=1
            except Exception:c["field_failures"]+=1
        finally:
            if path.is_file():path.unlink()
    c["outcome"]="NOMINAL_CONDITIONAL_EVALUATION_COMPLETE" if c["field_evaluations"]==3 and c["neighbors_evaluated"]==22 and not c["transport_stopped"] else "PARTIAL_OR_UNAVAILABLE"

def main():
    parser=argparse.ArgumentParser();parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c=counters()
    try:
        live_guard()
        inventory=model_inventory()
        out=pathlib.Path(os.environ["RUNNER_TEMP"])/"prf-nominal-envelope-v1";out.mkdir(mode=0o700,exist_ok=False)
        with tempfile.TemporaryDirectory(dir=os.environ["RUNNER_TEMP"]) as d:
            acquire(c,inventory,out,pathlib.Path(d),time.monotonic()+120)
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"]=="NOMINAL_CONDITIONAL_EVALUATION_COMPLETE" else 1
if __name__=="__main__":raise SystemExit(main())
