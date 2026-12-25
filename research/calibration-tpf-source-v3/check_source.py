"""One bounded official original-byte retrieval check; no astronomy computation or artifacts."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from urllib.parse import urlparse

MAX=67108864
CATEGORIES={"NETWORK","NON200","SIZE","SHA","IDENTITY","LOCAL","GATE"}
HERE=Path(__file__).resolve().parent
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def verify(p,r):
    try:
        if p.stat().st_size!=r["bytes"]: return "SIZE"
        if sha(p)!=r["sha256"]:return "SHA"
        with p.open("rb") as f:raw=f.read(min(184320,r["bytes"]))
        cards={};end=False
        for i in range(0,len(raw),80):
            c=raw[i:i+80].decode("ascii");k=c[:8].strip()
            if i==0 and k!="SIMPLE":return "IDENTITY"
            if k=="END":end=True;break
            if c[8:10]=="= " and k in ("SIMPLE","TICID","SECTOR","TELESCOP"):
                if k in cards:return "IDENTITY"
                cards[k]=c[10:].split("/")[0].strip().strip(chr(39)).strip()
        if not end or cards.get("SIMPLE")!="T" or int(cards.get("TICID","-1"))!=r["tic"] or int(cards.get("SECTOR","-1"))!=r["sector"] or ("TELESCOP" in cards and cards["TELESCOP"].upper()!="TESS"):return "IDENTITY"
        return "PASS"
    except (ValueError,UnicodeError):return "IDENTITY"
    except OSError:return "LOCAL"

def transfer(r,d):
    p=d/"original.fits"
    try:
        x=subprocess.run(["curl","--proto","=https","--fail","--silent","--connect-timeout","12","--max-time","60","--max-filesize",str(MAX),"--retry","0","--max-redirs","0","--output",str(p),"--write-out","%{http_code}",r["url"]],capture_output=True,timeout=65)
        if x.returncode:return "NETWORK" if x.returncode in (5,6,7,18,28,35,52,55,56,60) else "NON200" if x.returncode==22 else "SIZE" if x.returncode==63 else "LOCAL"
        if x.stdout!=b"200":return "NON200"
        return verify(p,r)
    except subprocess.TimeoutExpired:return "NETWORK"
    except OSError:return "LOCAL"
    finally:p.unlink(missing_ok=True)

def synthetic_test(d):
    def make(cards):
        raw=b"".join(s.encode("ascii").ljust(80,b" ") for s in cards)
        return raw.ljust(2880,b" ")
    cards=["SIMPLE  = T","TICID   = 7","SECTOR  = 2","TELESCOP= 'TESS'","END"]
    p=d/"synthetic.fits"
    def recipe(data):
        p.write_bytes(data)
        return dict(bytes=len(data),sha256=sha(p),tic=7,sector=2)
    good=recipe(make(cards))
    assert verify(p,good)=="PASS"
    assert verify(p,dict(good,bytes=1))=="SIZE"
    assert verify(p,dict(good,sha256="0"*64))=="SHA"
    assert verify(p,dict(good,tic=8))=="IDENTITY"
    assert verify(p,dict(good,sector=3))=="IDENTITY"
    assert verify(p,recipe(make(cards[:-1])))=="IDENTITY"
    assert verify(p,recipe(make(cards[:-1]+["TICID   = 8","END"])))=="IDENTITY"
    assert verify(p,recipe(make(cards).replace(b"SIMPLE",b"INVALID",1)))=="IDENTITY"
    p.unlink();assert not p.exists()

def main():
    os.umask(0o077)
    temp_root=os.environ["RUNNER_TEMP"]
    if os.environ.get("GITHUB_REF")!="refs/heads/research-calibration-prospective" or os.environ.get("GITHUB_RUN_ATTEMPT")!="1":
        return 2
    roster=json.loads((HERE/"manifest.json").read_text())
    assert len(roster)==2 and [r["label"] for r in roster]==["A","B"]
    for r in roster:
        u=urlparse(r["url"])
        assert u.scheme=="https" and u.hostname=="archive.stsci.edu" and u.username is None and u.query=="" and u.fragment=="" and u.path.endswith("/"+r["filename"]) and 0<r["bytes"]<=MAX
    with tempfile.TemporaryDirectory(prefix="tpf-source-v3-",dir=temp_root) as tmp:
        d=Path(tmp);synthetic_test(d)
        print("SOURCE_VERIFIER_SYNTHETIC_PASS",flush=True)
        results=[]
        for r in roster:
            status=transfer(r,d)
            assert not (d/"original.fits").exists()
            if status=="PASS":print(r["label"]+" PASS",flush=True)
            else:print(r["label"]+" FAIL "+(status if status in CATEGORIES else "GATE"),flush=True)
            results.append(status)
    return 0 if all(x=="PASS" for x in results) else 1

if __name__=="__main__":
    try:raise SystemExit(main())
    except (AssertionError,OSError,ValueError,KeyError,UnicodeError,TypeError):
        print("SOURCE_VERIFIER_GATE_FAILED",flush=True);raise SystemExit(2)
