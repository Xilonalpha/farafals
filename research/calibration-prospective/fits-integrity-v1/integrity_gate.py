#!/usr/bin/env python3
"""Bounded original-public-TPF raw checksum diagnosis, no inference."""
import argparse, collections, concurrent.futures, contextlib, hashlib, io, json
import os, re, subprocess, sys, tempfile, warnings
from pathlib import Path
import numpy as np
from astropy.io import fits
BASE=Path(__file__).resolve().parent
MIB=1048576
BLOCK=2880
MASK=0xffffffff
CLASSES=("PRIMARY","PIXELS","APERTURE","OTHER")
STATUSES=("PASS","FAIL","MISSING","EXCEPTION")
MODES=("RAW_CHECKSUM","RAW_DATASUM","FRESH_CHECKSUM","FRESH_DATASUM",
       "POSTVERIFY_CHECKSUM","POSTVERIFY_DATASUM")
CODES=("TRANSPORT","TRANSFER_IDENTITY","RAW_STRUCTURE","FITS_IDENTITY","ASTROPY_STRUCTURE","SOURCE_MUTATED","LOCAL_FAIL")
COUNT_KEYS=("attempted_targets","official_requests","exact_tpf","raw_exact_layout","astro_offset_agrees",
            "header_reserialization_differs","header_reserialization_checked","astro_structure_verified","target_receipt_complete",
            "target_all_declared_checks_agree","target_ineligible","raw_hdus_checked","old_flow_no_declared_failure","old_flow_structure_exception")+CODES+tuple(
    f"{h}_{m}_{z}" for h in CLASSES for m in MODES for z in STATUSES)+tuple(
    f"{h}_{k}" for h in CLASSES for k in ("OLD_FLOW_FIRST_CHECKSUM_FAILURE","OLD_FLOW_FIRST_DATASUM_FAILURE","OLD_FLOW_FIRST_EXCEPTION","RAW_PASS_FRESH_FAIL","RAW_FAIL_FRESH_PASS",
                                         "FRESH_PASS_POSTVERIFY_FAIL","FRESH_FAIL_POSTVERIFY_PASS",
                                         "RAW_DATA_PASS_FRESH_FAIL","RAW_DATA_FAIL_FRESH_PASS"))
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL"
        super().__init__(self.code)
def need(x,code):
    if not bool(x):raise Gate(code)
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def validate_manifest(rows):
    need(len(rows)==2 and {(r["tic"],r["sector"]) for r in rows}=={(219338557,1),(21744120,25)},"LOCAL_FAIL")
    for r in rows:
        t=f'{r["tic"]:016d}';s=f's{r["sector"]:04d}';n=r["filename"]
        expected="https://archive.stsci.edu/missions/tess/tid/"+s+"/"+"/".join(t[i:i+4] for i in range(0,16,4))+"/"+n
        need(r["url"]==expected and re.fullmatch(r"tess\d{13}-s\d{4}-\d{16}-\d{4}-s_tp\.fits",n)
             and n.split("-")[1:3]==[s,t] and 0<r["bytes"]<=64*MIB
             and r["bytes"]%BLOCK==0 and re.fullmatch("[a-f0-9]{64}",r["sha256"]),"LOCAL_FAIL")
    return rows
def get(r,path,c):
    need(c["official_requests"]==0,"LOCAL_FAIL");c["official_requests"]+=1
    cmd=["curl","-q","--proto","=https","--fail","--silent","--connect-timeout","12","--max-time","60",
         "--max-filesize",str(64*MIB),"--retry","0","--max-redirs","0","--output",str(path),
         "--write-out","%{http_code}",r["url"]]
    try:
        x=subprocess.run(cmd,capture_output=True,timeout=63)
        need(x.returncode==0 and x.stdout==b"200" and path.is_file() and 0<path.stat().st_size<=64*MIB,"TRANSPORT")
    except (subprocess.TimeoutExpired,OSError):raise Gate("TRANSPORT") from None
def fold(n):
    need(n>=0,"RAW_STRUCTURE")
    while n>>32:n=(n&MASK)+(n>>32)
    return n
def sum32(b,prior=0):
    # Independent raw-record arithmetic. Never reconstruct header cards for this.
    need(len(b)%4==0,"RAW_STRUCTURE")
    return fold(prior+int(np.frombuffer(b,dtype=">u4").sum(dtype=np.uint64)))
def read_exact(f,n):
    b=f.read(n);need(len(b)==n,"RAW_STRUCTURE");return b
def value(card):
    need(card[8:10]==b"= ","RAW_STRUCTURE")
    try:s=card[10:].decode("ascii").lstrip()
    except UnicodeError:raise Gate("RAW_STRUCTURE") from None
    if s.startswith("'"):
        # Structural strings use no escaped quotes; reject rather than infer.
        m=re.fullmatch(r"'([^']*)'\s*(?:/.*)?",s)
        need(m is not None,"RAW_STRUCTURE")
        return m.group(1).strip()
    return s.split("/",1)[0].strip()
def intval(cards,k,default=None):
    if k not in cards:
        need(default is not None,"RAW_STRUCTURE");return default
    v=cards[k];need(re.fullmatch(r"[+-]?[0-9]+",v) is not None,"RAW_STRUCTURE")
    return int(v)
def padded(n):
    need(n>=0,"RAW_STRUCTURE")
    return ((n+BLOCK-1)//BLOCK)*BLOCK
def checks(h,s,d):
    c=h.get("CHECKSUM");v=h.get("DATASUM")
    a="MISSING" if c is None else ("PASS" if re.fullmatch(r"[A-Za-z0-9]{16}",c) and s==MASK else "FAIL")
    b="MISSING" if v is None else ("PASS" if re.fullmatch(r"[0-9]+",v) and 0<=int(v)<=MASK and int(v)==d else "FAIL")
    return a,b
def raw_scan(path,r):
    size=path.stat().st_size
    need(size<=64*MIB and size>0 and size%BLOCK==0,"RAW_STRUCTURE")
    rows=[]
    with path.open("rb") as f:
        while f.tell()<size:
            start=f.tell();header_sum=0;header_hash=hashlib.sha256();cards={};end=False
            ncard=0;first=None
            while not end:
                need(f.tell()+BLOCK<=size,"RAW_STRUCTURE")
                block=read_exact(f,BLOCK);header_sum=sum32(block,header_sum);header_hash.update(block)
                need(all(32<=v<=126 for v in block),"RAW_STRUCTURE")
                for i in range(0,BLOCK,80):
                    card=block[i:i+80];k=card[:8].decode("ascii").strip()
                    if ncard==0:first=k
                    ncard+=1
                    if k=="END":
                        need(card[8:]==b" "*72 and block[i+80:]==b" "*(BLOCK-i-80),"RAW_STRUCTURE")
                        end=True;break
                    if k in ("SIMPLE","XTENSION","BITPIX","NAXIS","PCOUNT","GCOUNT","GROUPS","EXTNAME","CHECKSUM","DATASUM","TICID","SECTOR","TELESCOP") or re.fullmatch(r"NAXIS[0-9]+",k):
                        need(k not in cards,"RAW_STRUCTURE");cards[k]=value(card)
            data_start=f.tell()
            if not rows:
                need(first=="SIMPLE" and cards.get("SIMPLE")=="T","RAW_STRUCTURE")
                need(intval(cards,"TICID")==r["tic"] and intval(cards,"SECTOR")==r["sector"] and cards.get("TELESCOP","").upper()=="TESS","FITS_IDENTITY")
                typ="PRIMARY"
            else:
                need(first=="XTENSION" and cards.get("XTENSION") in ("BINTABLE","IMAGE"),"RAW_STRUCTURE")
                typ=cards.get("EXTNAME","").upper()
                typ=typ if typ in ("PIXELS","APERTURE") else "OTHER"
                need("PCOUNT" in cards and "GCOUNT" in cards,"RAW_STRUCTURE")
            bits=intval(cards,"BITPIX");naxis=intval(cards,"NAXIS")
            need(bits in (8,16,32,64,-32,-64) and 0<=naxis<=999 and cards.get("GROUPS","F")=="F","RAW_STRUCTURE")
            p=intval(cards,"PCOUNT",0);g=intval(cards,"GCOUNT",1)
            need(0<=p<=size and g==1,"RAW_STRUCTURE")
            dims=[intval(cards,"NAXIS"+str(i)) for i in range(1,naxis+1)]
            need(all(0<=v<=size for v in dims) and
                 all(1<=int(k[5:])<=naxis for k in cards if re.fullmatch(r"NAXIS[0-9]+",k)),"RAW_STRUCTURE")
            num=0 if naxis==0 else 1
            for v in dims:
                num*=v;need(num<=size,"RAW_STRUCTURE")
            if typ=="PRIMARY" or cards.get("XTENSION")=="IMAGE":need(p==0,"RAW_STRUCTURE")
            if cards.get("XTENSION")=="BINTABLE":need(bits==8 and naxis==2,"RAW_STRUCTURE")
            data_n=(abs(bits)//8)*(num+p)
            span=padded(data_n);need(data_start+span<=size,"RAW_STRUCTURE")
            remain=span;data_sum=0
            while remain:
                n=min(remain,128*BLOCK);data_sum=sum32(read_exact(f,n),data_sum);remain-=n
            a,b=checks(cards,fold(header_sum+data_sum),data_sum)
            rows.append(dict(hdr=start,dat=data_start,span=span,typ=typ,header_sha=header_hash.hexdigest(),raw_checksum=a,raw_datasum=b))
        need(f.tell()==size and bool(rows),"RAW_STRUCTURE")
    return rows
def astro_verify(path,rows):
    # Fresh and previous call contexts separate, no data access or write.
    # Per method use a new readonly open so verify_checksum header mutation
    # cannot influence verify_datasum. Previous context reproduces hd.verify.
    out={};offsets=True;structure=True;reserializations=0;serialization_checked=0
    for context in ("FRESH","POSTVERIFY"):
        for method in ("CHECKSUM","DATASUM"):
            results=["EXCEPTION"]*len(rows)
            try:
                with fits.open(path,mode="readonly",memmap=True,checksum=False,lazy_load_hdus=False) as hd:
                    if context=="POSTVERIFY":hd.verify("exception")
                    need(len(hd)==len(rows),"ASTROPY_STRUCTURE")
                    for i,(h,r) in enumerate(zip(hd,rows)):
                        info=h.fileinfo()
                        matches=(info["hdrLoc"]==r["hdr"] and info["datLoc"]==r["dat"] and info["datSpan"]==r["span"])
                        if not matches:offsets=False;continue
                        try:
                            ans=getattr(h,"verify_"+method.lower())()
                            results[i]={0:"FAIL",1:"PASS",2:"MISSING"}.get(ans,"EXCEPTION")
                        except Exception:results[i]="EXCEPTION"
            except Exception:
                structure=False;offsets=False
            out[context+"_"+method]=results
    # Separate diagnostic reserialization, never used for raw arithmetic.
    try:
        with fits.open(path,mode="readonly",memmap=True,checksum=False,lazy_load_hdus=False) as hd:
            if len(hd)!=len(rows):structure=False
            else:
                for h,r in zip(hd,rows):
                    try:
                        s=h.header.tostring().encode("ascii")
                        serialization_checked+=1
                        reserializations+=int(hashlib.sha256(s).hexdigest()!=r["header_sha"])
                    except Exception:structure=False
    except Exception:structure=False
    return out,offsets,structure,reserializations,serialization_checked
def old_flow(path,rows,c):
    # Reproduce the checksum part of V5A rev4 exactly, preserving first failure.
    try:
        with fits.open(path,memmap=True) as hd:
            hd.verify("exception")
            need(len(hd)==len(rows),"ASTROPY_STRUCTURE")
            for h,r in zip(hd,rows):
                typ=r["typ"]
                try:
                    if "CHECKSUM" in h.header and h.verify_checksum()!=1:
                        c[f"{typ}_OLD_FLOW_FIRST_CHECKSUM_FAILURE"]+=1;return
                    if "DATASUM" in h.header and h.verify_datasum()!=1:
                        c[f"{typ}_OLD_FLOW_FIRST_DATASUM_FAILURE"]+=1;return
                except Exception:
                    c[f"{typ}_OLD_FLOW_FIRST_EXCEPTION"]+=1;return
            c["old_flow_no_declared_failure"]+=1
    except Exception:c["old_flow_structure_exception"]+=1
def analyze(path,r,c):
    need(path.stat().st_size==r["bytes"] and sha(path)==r["sha256"],"TRANSFER_IDENTITY")
    c["exact_tpf"]+=1
    rows=raw_scan(path,r);c["raw_exact_layout"]+=1
    result,offsets,structure,rediff,serialchecked=astro_verify(path,rows)
    old_flow(path,rows,c)
    c["header_reserialization_checked"]+=serialchecked
    if offsets:c["astro_offset_agrees"]+=1
    if structure:c["astro_structure_verified"]+=1
    c["header_reserialization_differs"]+=rediff
    eligible=offsets and structure and c["old_flow_no_declared_failure"]==1
    for i,x in enumerate(rows):
        h=x["typ"];c["raw_hdus_checked"]+=1
        z={"RAW_CHECKSUM":x["raw_checksum"],"RAW_DATASUM":x["raw_datasum"]}
        z.update({k:v[i] for k,v in result.items()})
        for m,v in z.items():c[f"{h}_{m}_{v}"]+=1
        for rk,fk,label in (("RAW_CHECKSUM","FRESH_CHECKSUM","RAW_PASS_FRESH_FAIL"),
                            ("FRESH_CHECKSUM","RAW_CHECKSUM","RAW_FAIL_FRESH_PASS"),
                            ("FRESH_CHECKSUM","POSTVERIFY_CHECKSUM","FRESH_PASS_POSTVERIFY_FAIL"),
                            ("POSTVERIFY_CHECKSUM","FRESH_CHECKSUM","FRESH_FAIL_POSTVERIFY_PASS"),
                            ("RAW_DATASUM","FRESH_DATASUM","RAW_DATA_PASS_FRESH_FAIL"),
                            ("FRESH_DATASUM","RAW_DATASUM","RAW_DATA_FAIL_FRESH_PASS")):
            if z[rk]=="PASS" and z[fk]=="FAIL":c[f"{h}_{label}"]+=1
        # Both raw and library must agree; absent declarations are unavailable,
        # not positive integrity. No source eligibility or waiver on disagreement.
        for key in ("CHECKSUM","DATASUM"):
            if not all(z[m+"_"+key]=="PASS" for m in ("RAW","FRESH","POSTVERIFY")):eligible=False
    need(path.stat().st_size==r["bytes"] and sha(path)==r["sha256"],"SOURCE_MUTATED")
    c["target_receipt_complete"]+=1
    c["target_all_declared_checks_agree" if eligible else "target_ineligible"]+=1
def run_case(r,d,c):
    c["attempted_targets"]=1
    try:
        f=d/"tpf.fits";get(r,f,c);analyze(f,r,c)
    except Gate as e:c[e.code]+=1;c["target_ineligible"]+=1
    except Exception:c["LOCAL_FAIL"]+=1
def live_guard():
    """Only a new one-file trigger push after the exact synthetic commit."""
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective" and
         os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals" and
         os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    t=BASE/"LIVE-ONCE-INTEGRITY.json"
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


def aggregate(case_stats,terminal,unexpected=False):
    partial=not terminal or any(c["LOCAL_FAIL"] for c in case_stats)
    vals={k:(sum(c[k] for c in case_stats) if not partial or any(k in c for c in case_stats) else None)
          for k in COUNT_KEYS}
    if unexpected:vals["LOCAL_FAIL"]=(vals["LOCAL_FAIL"] or 0)+1
    vals.update(scope="RAW_TPF_INTEGRITY_DIAGNOSTIC_ONLY",
                receipt_status=("PARTIAL_LOWER_BOUNDS_OR_UNKNOWN" if partial else "TERMINAL_ATTEMPT_RECEIPTS"),
                physical_completeness="UNAVAILABLE",calibrated_FPP="UNAVAILABLE",calibrated_NFPP="UNAVAILABLE",calibrated_FAP="UNAVAILABLE")
    return vals
def run_live(rows,stats):
    live_guard();need(len(rows)==len(stats)==2,"LOCAL_FAIL");os.umask(0o077)
    with tempfile.TemporaryDirectory(prefix="sintesys-integrity-",dir=os.environ["RUNNER_TEMP"]) as td:
        def one(pair):
            r,c=pair
            with tempfile.TemporaryDirectory(dir=td) as s:run_case(r,Path(s),c)
        with concurrent.futures.ThreadPoolExecutor(2) as ex:list(ex.map(one,zip(rows,stats)))
    v=aggregate(stats,True)
    # A completed negative integrity diagnosis is an experimental negative, not
    # a transport success disguised as science. Raw receipt completeness is
    # distinct from all-checks pass and source suitability.
    return v,0 if v["receipt_status"]=="TERMINAL_ATTEMPT_RECEIPTS" and v["target_receipt_complete"]==2 else 1
def main():
    a=argparse.ArgumentParser();a.add_argument("--live",action="store_true");args=a.parse_args()
    if not args.live:raise Gate("LOCAL_FAIL")
    stats=[collections.Counter(),collections.Counter()];code=1
    with warnings.catch_warnings(record=True),contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
        try:v,code=run_live(validate_manifest(json.loads((BASE/"manifest.json").read_text())),stats)
        except Exception:v=aggregate(stats,False,True)
    print(json.dumps(v,sort_keys=True));return code
if __name__=="__main__":sys.exit(main())
