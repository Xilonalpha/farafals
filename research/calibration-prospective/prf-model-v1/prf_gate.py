#!/usr/bin/env python3
"""Public calibration-model-only proof, not an observational/source fit."""
import argparse,hashlib,json,math,os,re,subprocess,sys,tempfile
from pathlib import Path
from decimal import Decimal, InvalidOperation
from fractions import Fraction
import numpy as np
BASE=Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"fits-integrity-v1"))
import integrity_gate as raw
LIMIT=2*1024*1024
CODES={"LOCAL_FAIL","SOURCE_TRANSFER","LAYOUT","DECLARED_INTEGRITY","HEADER_IDENTITY","MODEL_DATA","UNCERTAINTY_DATA","PHASE_LAYOUT","INTERPOLATION"}
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL"
        super().__init__(self.code)
def need(x,code):
    if not x:raise Gate(code)
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def live_guard():
    """Only a new one-file trigger push after the exact synthetic commit."""
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective" and
         os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals" and
         os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    t=BASE/"LIVE-ONCE-PRF-MODEL.json"
    need(t.is_file() and not t.is_symlink(),"LOCAL_FAIL")
    z=json.loads(t.read_text())
    need(set(z)=={"synthetic_sha","synthetic_run_id","synthetic_workflow_id","manifest_sha256"},"LOCAL_FAIL")
    p=z["synthetic_sha"]; h=os.environ["GITHUB_SHA"]
    need(re.fullmatch(r"[a-f0-9]{40}",p) and re.fullmatch(r"[a-f0-9]{40}",h) and p!=h and
         type(z["synthetic_run_id"]) is int and z["synthetic_run_id"]>0 and
         type(z["synthetic_workflow_id"]) is int and z["synthetic_workflow_id"]>0 and
         z["manifest_sha256"]==sha(BASE/"SHA256SUMS.txt"),"LOCAL_FAIL")
    event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    trigger=str(t.relative_to(BASE.parents[2]))
    need(event["before"]==p and event["after"]==h and event["ref"]==os.environ["GITHUB_REF"] and
         not event.get("forced",True) and len(event["commits"])==1,"LOCAL_FAIL")
    commit=event["commits"][0]
    # GitHub Actions push event commit objects omit added/removed/modified.
    # Require the immutable single-commit identity, actual sole parent and actual
    # delta; never trust an unavailable file-list field or reconstructed payload.
    need(commit["id"]==h,"LOCAL_FAIL")
    head=subprocess.run(["git","rev-parse","HEAD"],cwd=BASE,capture_output=True,timeout=10)
    need(head.returncode==0 and head.stdout.decode().strip()==h,"LOCAL_FAIL")
    obj=subprocess.run(["git","cat-file","-p",h],cwd=BASE,capture_output=True,timeout=10)
    need(obj.returncode==0,"LOCAL_FAIL")
    headers=obj.stdout.split(b"\n\n",1)[0]
    parents=[line[7:] for line in headers.splitlines() if line.startswith(b"parent ")]
    need(parents==[p.encode("ascii")],"LOCAL_FAIL")
    proc=subprocess.run(["git","diff","--name-status","--no-renames",p,h,"--"],cwd=BASE,capture_output=True,timeout=10)
    need(proc.returncode==0 and proc.stdout.decode().splitlines()==["A\t"+trigger],"LOCAL_FAIL")
    return z







def validate_manifest(rows):
    expected={(4,ccd,r,c) for ccd,cols in ((3,(1580,2092)),(4,(45,557))) for r in (1536,2048) for c in cols}
    need(len(rows)==8 and {(v["camera"],v["ccd"],v["row"],v["col"]) for v in rows}==expected,"LOCAL_FAIL")
    for v in rows:
        filename=f'tess2018243163601-prf-4-{v["ccd"]}-row{v["row"]:04d}-col{v["col"]:04d}.fits'
        url=f'https://archive.stsci.edu/missions/tess/models/prf_fitsfiles/start_s0001/cam4_ccd{v["ccd"]}/'+filename
        need(set(v)=={"camera","ccd","row","col","filename","url"} and v["filename"]==filename and v["url"]==url,"LOCAL_FAIL")
def transfer(r,path):
    cmd=["curl","-q","--proto","=https","--fail","--silent","--connect-timeout","10","--max-time","20",
         "--max-filesize",str(LIMIT),"--retry","0","--max-redirs","0","--output",str(path),"--write-out","%{http_code}",r["url"]]
    try:
        p=subprocess.run(cmd,capture_output=True,timeout=23)
        need(p.returncode==0 and p.stdout==b"200" and path.is_file() and 0<path.stat().st_size<=LIMIT,"SOURCE_TRANSFER")
    except (OSError,subprocess.TimeoutExpired):raise Gate("SOURCE_TRANSFER") from None
KEYS=set(("SIMPLE XTENSION BITPIX NAXIS NAXIS1 NAXIS2 PCOUNT GCOUNT GROUPS CHECKSUM DATASUM BSCALE BZERO BLANK EXTNAME CAMERA CCD WCSNAMEP WCSAXESP CTYPE1P CTYPE2P CUNIT1P CUNIT2P CRPIX1P CRPIX2P CRVAL1P CRVAL2P CDELT1P CDELT2P").split())
PHYSICAL_KEYS={k for k in KEYS if k.endswith('P')}
def number(h,k,d=None):
    if k not in h and d is not None:return d
    try:x=float(h[k].replace("D","E"))
    except (KeyError,ValueError,TypeError):raise Gate("HEADER_IDENTITY") from None
    need(math.isfinite(x),"HEADER_IDENTITY");return x
def scan(path):
    size=path.stat().st_size
    need(size<=LIMIT and size>0 and size%raw.BLOCK==0,"LAYOUT")
    result=[]
    with path.open("rb") as f:
        while f.tell()<size:
            need(len(result)<2,"LAYOUT")
            header_sum=0;h={};end=False;first=None
            while not end:
                need(f.tell()+raw.BLOCK<=size,"LAYOUT")
                b=raw.read_exact(f,raw.BLOCK);header_sum=raw.sum32(b,header_sum)
                need(all(32<=x<=126 for x in b),"LAYOUT")
                for i in range(0,raw.BLOCK,80):
                    c=b[i:i+80];k=c[:8].decode("ascii").strip()
                    if first is None:first=k
                    if k=="END":
                        need(c[8:]==b" "*72 and b[i+80:]==b" "*(raw.BLOCK-i-80),"LAYOUT")
                        end=True;break
                    if re.fullmatch(r"(?:PC|CD)\d+_\d+P",k) or re.match(r"^CROTA\d+P$",k):
                        # No implicit physical rotation or competing CD matrix.
                        raise Gate("HEADER_IDENTITY")
                    if k in KEYS or re.fullmatch(r"NAXIS[0-9]+",k):
                        need(k not in h,"LAYOUT");h[k]=raw.value(c)
            if not result:need(first=="SIMPLE" and h.get("SIMPLE")=="T","LAYOUT")
            else:need(first=="XTENSION" and h.get("XTENSION")=="IMAGE" and h.get("PCOUNT")=="0" and h.get("GCOUNT")=="1","LAYOUT")
            need(h.get("BITPIX") in ("-32","-64") and h.get("NAXIS")=="2" and h.get("NAXIS1")==h.get("NAXIS2")=="117" and h.get("GROUPS","F")=="F" and h.get("PCOUNT","0")=="0" and h.get("GCOUNT","1")=="1","LAYOUT")
            need(not any(k.startswith("NAXIS") and k not in ("NAXIS","NAXIS1","NAXIS2") for k in h) and "BLANK" not in h and number(h,"BSCALE",1)==1 and number(h,"BZERO",0)==0,"LAYOUT")
            typ=">f4" if h["BITPIX"]=="-32" else ">f8";count=117*117*int(h["BITPIX"])/-8
            need(count.is_integer(),"LAYOUT");count=int(count)
            span=raw.padded(count)
            need(f.tell()+span<=size,"LAYOUT")
            b=raw.read_exact(f,span);data_sum=raw.sum32(b)
            ca,da=raw.checks(h,raw.fold(header_sum+data_sum),data_sum)
            need(ca in ("PASS","MISSING") and da in ("PASS","MISSING"),"DECLARED_INTEGRITY")
            # These are calibration model arrays, not observational data.
            arr=np.frombuffer(b[:count],dtype=typ).astype(np.float64).reshape(117,117)
            result.append((h,arr,ca,da))
        need(f.tell()==size and len(result)==2,"LAYOUT")
    return result
def declared_interval(h,key):
    # Bound only decimal serialization rounding, not physical uncertainty.
    try:
        s=h[key].replace("D","E")
        d=Decimal(s)
        need(d.is_finite(),"HEADER_IDENTITY")
        # Integer literals are exact. A decimal/exponent token may round by
        # at most half the least printed decimal place.
        eps=Fraction(0) if re.fullmatch(r"[+-]?[0-9]+",s) else Fraction(Decimal(1).scaleb(d.as_tuple().exponent))/2
        q=Fraction(d)
    except (KeyError,InvalidOperation,ValueError,TypeError):raise Gate("HEADER_IDENTITY") from None
    return q-eps,q+eps
def validate_grid_header(h,r):
    # Documented physical WCS maps image centre to named grid location.
    # Require explicit physical axes/units; camera/CCD declarations must agree
    # if present, otherwise only service path binds detector.
    for k,v in (("WCSNAMEP","PHYSICAL"),("CTYPE1P","RAWX"),("CTYPE2P","RAWY"),("CUNIT1P","PIXEL"),("CUNIT2P","PIXEL")):
        need(h.get(k,"").upper()==v,"HEADER_IDENTITY")
    if "WCSAXESP" in h:need(number(h,"WCSAXESP")==2,"HEADER_IDENTITY")
    for k,v in (("CAMERA",r["camera"]),("CCD",r["ccd"])):
        if k in h:need(number(h,k)==v,"HEADER_IDENTITY")
    for j,key in ((1,"col"),(2,"row")):
        pix=declared_interval(h,f"CRPIX{j}P");val=declared_interval(h,f"CRVAL{j}P");step=declared_interval(h,f"CDELT{j}P")
        nominal=Fraction(1,9)
        need(step[0]>0 and step[0]<=nominal<=step[1],"HEADER_IDENTITY")
        # Each of 117 centers is at most 58 steps from index 59.
        # The entire decimal step interval must uniquely identify the nominal
        # lattice at that span, not merely contain 1/9. Half a nominal
        # subpixel is the nearest-grid ambiguity boundary, not a physical
        # uncertainty or a fitted tolerance.
        need(58*max(abs(d-nominal) for d in step)<nominal/2,"HEADER_IDENTITY")
        center=[v+(59-p)*d for v in val for p in pix for d in step]
        need(min(center)<=Fraction(r[key])<=max(center),"HEADER_IDENTITY")
def phases(arr):
    need(arr.shape==(117,117),"PHASE_LAYOUT")
    # Explicit offsets 0 through 8, not fractional source coordinates.
    res=np.stack([arr[y::9,x::9] for y in range(9) for x in range(9)])
    need(res.shape==(81,13,13),"PHASE_LAYOUT")
    # Independent index enumeration of every interleaved element once.
    for i,(y,x) in enumerate((a,b) for a in range(9) for b in range(9)):
        expect=np.array([[arr[y+9*j,x+9*k] for k in range(13)] for j in range(13)])
        need(np.array_equal(res[i],expect),"PHASE_LAYOUT")
    return res
def audit(path,r):
    before=sha(path);items=scan(path)
    h,a,_,_=items[0];hu,u,_,_=items[1]
    validate_grid_header(h,r)
    # README identifies image 2 as uncertainty; do not infer confidence level.
    # A missing name cannot hide partial or contradictory physical axes.
    if PHYSICAL_KEYS.intersection(hu):validate_grid_header(hu,r)
    for k,v in (("CAMERA",r["camera"]),("CCD",r["ccd"])):
        if k in hu:need(number(hu,k)==v,"HEADER_IDENTITY")
    need(np.all(np.isfinite(a)) and np.all(a>=0),"MODEL_DATA")
    need(np.all(np.isfinite(u)) and np.all(u>=0),"UNCERTAINTY_DATA")
    model=phases(a);err=phases(u)
    sums=model.sum(axis=(1,2))
    need(np.all(np.isfinite(sums)) and np.all(sums>0),"MODEL_DATA")
    need(sha(path)==before,"SOURCE_TRANSFER")
    return {"sha256":before,"bytes":path.stat().st_size,"model":model,"uncertainty":err,
            "check_pass":sum(x[2]=="PASS" for x in items),"check_missing":sum(x[2]=="MISSING" for x in items),
            "data_pass":sum(x[3]=="PASS" for x in items),"data_missing":sum(x[3]=="MISSING" for x in items),
            "detector_header_both":all(k in h for k in ("CAMERA","CCD"))}
def validate_model_midpoint(arrays):
    need(len(arrays)==4 and all(x.shape==(81,13,13) for x in arrays),"INTERPOLATION")
    a,b,c,d=arrays
    # Numerical calibration-grid midpoint only; NOT LC/source coordinate.
    staged=(a+(b-a)*.5)+((c+(d-c)*.5)-(a+(b-a)*.5))*.5
    direct=.25*(a+b+c+d)
    bound=128*np.spacing(np.maximum(np.max(np.stack([a,b,c,d]),axis=0),np.finfo(float).tiny))
    need(np.all(np.isfinite(staged)) and np.all(np.abs(staged-direct)<=bound),"INTERPOLATION")
    need(np.all(staged>=np.min(np.stack([a,b,c,d]),axis=0)-bound) and np.all(staged<=np.max(np.stack([a,b,c,d]),axis=0)+bound),"INTERPOLATION")
    return staged
def main():
    report={"scope":"CALIBRATION_MODEL_ONLY","official_calibration_requests":0,"model_files_verified":0,
            "model_phase_planes_verified":0,"uncertainty_phase_planes_verified":0,
            "declared_checksum_pass":0,"declared_checksum_missing":0,"declared_datasum_pass":0,"declared_datasum_missing":0,
            "detector_header_both_count":0,"technical_grid_midpoints_verified":0,
            "original_observation_requests":0,"gaia_source_rows_requested":0,
            "lc_to_prf_offset_verified":False,"physical_source_interpolation":False,"source_coverage_verified":False,
            "global_prf_tail_bound":None,"model_custody_digest":None,"model_custody_records":0,"fpp_nfpp_calibrated":False,"outcome":"LOCAL_FAIL"}
    custody=[]
    try:
        live_guard()
        rows=json.loads((BASE/"manifest.json").read_text());validate_manifest(rows)
        groups={3:[],4:[]}
        with tempfile.TemporaryDirectory(prefix="sintesys-prf-model-") as d:
            for r in rows:
                report["official_calibration_requests"]+=1
                path=Path(d)/r["filename"];transfer(r,path);out=audit(path,r)
                report["model_files_verified"]+=1;report["model_phase_planes_verified"]+=len(out["model"])
                report["uncertainty_phase_planes_verified"]+=len(out["uncertainty"])
                for key,source in (("declared_checksum_pass","check_pass"),("declared_checksum_missing","check_missing"),("declared_datasum_pass","data_pass"),("declared_datasum_missing","data_missing"),("detector_header_both_count","detector_header_both")):
                    report[key]+=int(out[source])
                custody.append({"url":r["url"],"bytes":out["bytes"],"sha256":out["sha256"]})
                groups[r["ccd"]].append(out["model"]);path.unlink()
            for group in groups.values():
                validate_model_midpoint(group);report["technical_grid_midpoints_verified"]+=1
        report["outcome"]="MODEL_METADATA_PASS"
    except Gate as e:report["outcome"]=e.code
    except raw.Gate as e:report["outcome"]="RAW_"+e.code
    except Exception:report["outcome"]="LOCAL_FAIL"
    report["model_custody_records"]=len(custody)
    if custody:report["model_custody_digest"]=hashlib.sha256(json.dumps(custody,sort_keys=True,separators=(",",":")).encode()).hexdigest()
    print(json.dumps(report,sort_keys=True))
    return 0 if report["outcome"]=="MODEL_METADATA_PASS" else 1
if __name__=="__main__":sys.exit(main())
