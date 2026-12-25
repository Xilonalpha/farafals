#!/usr/bin/env python3
"""Read-only exact TPF FITS checksum parity; no astronomical analysis."""
import argparse,collections,concurrent.futures,contextlib,ctypes,hashlib,io,json,os,re,subprocess,sys,tempfile,warnings
from pathlib import Path
import numpy as np
from astropy.io import fits
BASE=Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"fits-integrity-v1"))
import integrity_gate as raw
CLASSES=raw.CLASSES
STATES=("PASS","FAIL","MISSING","EXCEPTION")
MODES=("RAW_CHECKSUM","RAW_DATASUM","CFITSIO_CHECKSUM","CFITSIO_DATASUM","ASTROPY_CHECKSUM","ASTROPY_DATASUM","ASTROPY_POSTVERIFY_CHECKSUM","ASTROPY_POSTVERIFY_DATASUM")
CODES=("TRANSPORT","TRANSFER_IDENTITY","RAW_STRUCTURE","FITS_IDENTITY","CFITSIO_STRUCTURE","ASTROPY_STRUCTURE","SOURCE_MUTATED","LOCAL_FAIL")
COUNT_KEYS=("attempted_targets","official_requests","exact_tpf","raw_exact_layout","cfitsio_offsets_agree",
            "astropy_offsets_agree","target_receipt_complete","target_all_present_cards_verified",
            "target_complete_hdu_checksum_coverage","target_has_missing_hdu_checksum","target_has_missing_datasum",
            "target_present_declaration_failure_or_disagreement","target_mechanism_evidence_complete","raw_hdus_checked")+CODES+tuple(
    f"{h}_{m}_{z}" for h in CLASSES for m in MODES for z in STATES)+tuple(
    f"{h}_{k}" for h in CLASSES for k in (
      "CFITSIO_RAW_SUM_EXACT_PARITY","CFITSIO_RAW_SUM_ZERO_EQUIVALENCE_ONLY","CFITSIO_RAW_SUM_DISAGREEMENT",
      "ABSENT_DATASUM_NONZERO_PADDED_SUM","ABSENT_DATASUM_ZERO_PADDED_SUM",
      "CHECKSUM_ONLY_FULL_PARITY","ASTROPY_ACTUAL_SUM_REGEN_MATCH","ASTROPY_ACTUAL_SUM_REGEN_DIFF",
      "ASTROPY_ZERO_REGEN_MATCH","ASTROPY_ZERO_REGEN_DIFF","ASTROPY_REGEN_EXCEPTION",
      "ABSENT_DATASUM_MECHANISM_CONFIRMED","ABSENT_DATASUM_ZERO_CONTROL_CONFIRMED"))
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL";super().__init__(self.code)
def need(x,code):
    if not bool(x):raise Gate(code)
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def raw_sums(path,rows):
    # Independent prior validated raw implementation, original bytes, exact padded spans.
    out=[]
    with path.open("rb") as f:
        for x in rows:
            vals=[]
            for start,n in ((x["hdr"],x["dat"]-x["hdr"]),(x["dat"],x["span"])):
                f.seek(start);a=0
                while n:
                    k=min(n,128*raw.BLOCK);a=raw.sum32(raw.read_exact(f,k),a);n-=k
                vals.append(a)
            out.append((vals[1],raw.fold(vals[0]+vals[1])))
    return out
def cf(path,rows):
    # Exact official CFITSIO 4.8.0 built in reviewed workflow, no system fallback.
    lib=ctypes.CDLL(os.environ["CFITSIO_REFERENCE_LIB"])
    ip=ctypes.POINTER(ctypes.c_int); vp=ctypes.c_void_p
    lp=ctypes.POINTER(ctypes.c_longlong);up=ctypes.POINTER(ctypes.c_ulong)
    signatures={
      "ffopen":[ctypes.POINTER(vp),ctypes.c_char_p,ctypes.c_int,ip],
      "ffthdu":[vp,ip,ip],"ffmahd":[vp,ctypes.c_int,ip,ip],
      "ffghadll":[vp,lp,lp,lp,ip],"ffvcks":[vp,ip,ip,ip],
      "ffgcks":[vp,up,up,ip],"ffclos":[vp,ip]}
    for k,v in signatures.items():
        getattr(lib,k).argtypes=v;getattr(lib,k).restype=ctypes.c_int
    ptr=vp();status=ctypes.c_int()
    def call(k,*args):
        st=getattr(lib,k)(*args,ctypes.byref(status))
        need(st==0 and status.value==0,"CFITSIO_STRUCTURE")
    call("ffopen",ctypes.byref(ptr),os.fsencode(path),0)
    out=[];offsets=True
    try:
        n=ctypes.c_int();call("ffthdu",ptr,ctypes.byref(n))
        need(n.value==len(rows),"CFITSIO_STRUCTURE")
        for i,r in enumerate(rows,1):
            t=ctypes.c_int();call("ffmahd",ptr,i,ctypes.byref(t))
            h=ctypes.c_longlong();d=ctypes.c_longlong();e=ctypes.c_longlong()
            call("ffghadll",ptr,ctypes.byref(h),ctypes.byref(d),ctypes.byref(e))
            offsets=offsets and (h.value,d.value,e.value)==(r["hdr"],r["dat"],r["dat"]+r["span"])
            ds=ctypes.c_int();hs=ctypes.c_int()
            call("ffvcks",ptr,ctypes.byref(ds),ctypes.byref(hs))
            dv=ctypes.c_ulong();hv=ctypes.c_ulong()
            call("ffgcks",ptr,ctypes.byref(dv),ctypes.byref(hv))
            need(0<=dv.value<=raw.MASK and 0<=hv.value<=raw.MASK,"CFITSIO_STRUCTURE")
            m={0:"MISSING",1:"PASS",-1:"FAIL"}
            need(ds.value in m and hs.value in m,"CFITSIO_STRUCTURE")
            out.append((m[hs.value],m[ds.value],(dv.value,hv.value)))
    finally:
        st=ctypes.c_int()
        need(lib.ffclos(ptr,ctypes.byref(st))==0 and st.value==0,"CFITSIO_STRUCTURE")
    return out,offsets
def regeneration(path,rows,sums):
    # Exact diagnostic of Astropy private helper, separately opened read-only for
    # each input. Not a patched verifier and not a production admission path.
    out=[("NOT_APPLICABLE","NOT_APPLICABLE") for _ in rows]
    for i,(r,(d,_)) in enumerate(zip(rows,sums)):
        if r["raw_checksum"]=="MISSING" or r["raw_datasum"]!="MISSING":continue
        z=[]
        for v in (d,0):
            try:
                with fits.open(path,mode="readonly",memmap=True) as hd:
                    h=hd[i];orig=h.header["CHECKSUM"]
                    z.append("MATCH" if h._calculate_checksum(np.uint32(v))==orig else "DIFF")
            except Exception:z.append("EXCEPTION")
        out[i]=tuple(z)
    return out
def classify(path,r,c):
    need(path.stat().st_size==r["bytes"] and sha(path)==r["sha256"],"TRANSFER_IDENTITY")
    c["exact_tpf"]+=1
    rows=raw.raw_scan(path,r);c["raw_exact_layout"]+=1
    sums=raw_sums(path,rows)
    ref,cf_offsets=cf(path,rows)
    astro,a_offsets,a_struct,_,_=raw.astro_verify(path,rows)
    need(a_struct,"ASTROPY_STRUCTURE")
    if cf_offsets:c["cfitsio_offsets_agree"]+=1
    if a_offsets:c["astropy_offsets_agree"]+=1
    regs=regeneration(path,rows,sums)
    declared_ok=cf_offsets and a_offsets;full_checksum=True;some_present=False;missing_data=False;mechanism_ok=True;some_mechanism=False
    for i,(x,rs,(ch,cd,cs),regen) in enumerate(zip(rows,sums,ref,regs)):
        h=x["typ"];c["raw_hdus_checked"]+=1
        z={"RAW_CHECKSUM":x["raw_checksum"],"RAW_DATASUM":x["raw_datasum"],
           "CFITSIO_CHECKSUM":ch,"CFITSIO_DATASUM":cd,
           "ASTROPY_CHECKSUM":astro["FRESH_CHECKSUM"][i],"ASTROPY_DATASUM":astro["FRESH_DATASUM"][i],
           "ASTROPY_POSTVERIFY_CHECKSUM":astro["POSTVERIFY_CHECKSUM"][i],"ASTROPY_POSTVERIFY_DATASUM":astro["POSTVERIFY_DATASUM"][i]}
        for k,v in z.items():c[f"{h}_{k}_{v}"]+=1
        if rs==cs:c[f"{h}_CFITSIO_RAW_SUM_EXACT_PARITY"]+=1
        elif all(a==b or (a in (0,raw.MASK) and b in (0,raw.MASK)) for a,b in zip(rs,cs)):
            c[f"{h}_CFITSIO_RAW_SUM_ZERO_EQUIVALENCE_ONLY"]+=1
            declared_ok=False # strict parity gate; no silent normalization
        else:c[f"{h}_CFITSIO_RAW_SUM_DISAGREEMENT"]+=1;declared_ok=False
        for key in ("CHECKSUM","DATASUM"):
            a=z["RAW_"+key];b=z["CFITSIO_"+key]
            if a!="MISSING":some_present=True
            if (a,b) not in (("PASS","PASS"),("MISSING","MISSING")):declared_ok=False
        if x["raw_checksum"]!="PASS" or ch!="PASS":full_checksum=False
        if x["raw_datasum"]=="MISSING":
            missing_data=True;nonzero=rs[0] not in (0,raw.MASK)
            c[f"{h}_ABSENT_DATASUM_{'NONZERO' if nonzero else 'ZERO'}_PADDED_SUM"]+=1
            if x["raw_checksum"]=="PASS" and ch=="PASS" and cd=="MISSING":
                c[f"{h}_CHECKSUM_ONLY_FULL_PARITY"]+=1
                some_mechanism=True
                actual,zero=regen
                if actual in ("MATCH","DIFF"):c[f"{h}_ASTROPY_ACTUAL_SUM_REGEN_{actual}"]+=1
                else:c[f"{h}_ASTROPY_REGEN_EXCEPTION"]+=1
                if zero in ("MATCH","DIFF"):c[f"{h}_ASTROPY_ZERO_REGEN_{zero}"]+=1
                else:c[f"{h}_ASTROPY_REGEN_EXCEPTION"]+=1
                fresh=z["ASTROPY_CHECKSUM"];post=z["ASTROPY_POSTVERIFY_CHECKSUM"]
                if nonzero and actual=="MATCH" and zero=="DIFF" and fresh==post=="FAIL" and rs==cs:
                    c[f"{h}_ABSENT_DATASUM_MECHANISM_CONFIRMED"]+=1
                elif not nonzero and actual=="MATCH" and zero=="MATCH" and fresh==post=="PASS" and rs==cs:
                    c[f"{h}_ABSENT_DATASUM_ZERO_CONTROL_CONFIRMED"]+=1
                else:mechanism_ok=False
    need(path.stat().st_size==r["bytes"] and sha(path)==r["sha256"],"SOURCE_MUTATED")
    c["target_receipt_complete"]+=1
    if declared_ok and some_present:c["target_all_present_cards_verified"]+=1
    else:c["target_present_declaration_failure_or_disagreement"]+=1
    if full_checksum:c["target_complete_hdu_checksum_coverage"]+=1
    if any(x["raw_checksum"]=="MISSING" for x in rows):c["target_has_missing_hdu_checksum"]+=1
    if missing_data:c["target_has_missing_datasum"]+=1
    if mechanism_ok and some_mechanism and declared_ok and some_present:c["target_mechanism_evidence_complete"]+=1
def run_case(r,d,c):
    c["attempted_targets"]=1
    try:
        f=d/"tpf.fits";raw.get(r,f,c);classify(f,r,c)
    except (Gate,raw.Gate) as e:c[e.code]+=1
    except Exception:c["LOCAL_FAIL"]+=1
def live_guard():
    """Only a new one-file trigger push after the exact synthetic commit."""
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective" and
         os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals" and
         os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    t=BASE/"LIVE-ONCE-PARITY.json"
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



def aggregate(stats,terminal,unexpected=False):
    partial=not terminal or any(c["LOCAL_FAIL"] for c in stats)
    v={k:(sum(c[k] for c in stats) if not partial or any(k in c for c in stats) else None) for k in COUNT_KEYS}
    if unexpected:v["LOCAL_FAIL"]=(v["LOCAL_FAIL"] or 0)+1
    v.update(scope="EXACT_ORIGINAL_TPF_CHECKSUM_PARITY_ONLY",
             receipt_status=("PARTIAL_LOWER_BOUNDS_OR_UNKNOWN" if partial else "TERMINAL_ATTEMPT_RECEIPTS"),
             scientific_admission="UNCHANGED_INELIGIBLE_PENDING_REVIEW",
             physical_completeness="UNAVAILABLE",calibrated_FPP="UNAVAILABLE",calibrated_NFPP="UNAVAILABLE",calibrated_FAP="UNAVAILABLE")
    return v
def run_live(rows,stats):
    live_guard();need(len(rows)==len(stats)==2,"LOCAL_FAIL");os.umask(0o077)
    with tempfile.TemporaryDirectory(prefix="sintesys-parity-",dir=os.environ["RUNNER_TEMP"]) as td:
        def one(pair):
            r,c=pair
            with tempfile.TemporaryDirectory(dir=td) as s:run_case(r,Path(s),c)
        with concurrent.futures.ThreadPoolExecutor(2) as ex:list(ex.map(one,zip(rows,stats)))
    v=aggregate(stats,True)
    return v,0 if v["receipt_status"]=="TERMINAL_ATTEMPT_RECEIPTS" and v["target_receipt_complete"]==2 else 1
def main():
    a=argparse.ArgumentParser();a.add_argument("--live",action="store_true");args=a.parse_args()
    if not args.live:raise Gate("LOCAL_FAIL")
    stats=[collections.Counter(),collections.Counter()];code=1
    with warnings.catch_warnings(record=True),contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
        try:v,code=run_live(raw.validate_manifest(json.loads((BASE/"manifest.json").read_text())),stats)
        except Exception:v=aggregate(stats,False,True)
    print(json.dumps(v,sort_keys=True));return code
if __name__=="__main__":sys.exit(main())
