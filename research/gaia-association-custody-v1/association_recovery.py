"""One bounded public Gaia association recovery; encrypted receipt only."""
import argparse
import base64
import datetime
import hashlib
import json
import os
import pathlib
import re
import socket
import ssl
import subprocess
import time
import urllib.parse
import urllib.request
import urllib.error

import public_gaia_proof as g
import struct

EXOFOP="https://exofop.ipac.caltech.edu/tess/gototicid.php?target=150428135&json"
PREVIOUS_RATE_LIMIT_UTC=datetime.datetime(2026,12,25,11,10,14,357000,tzinfo=datetime.timezone.utc)
NOT_BEFORE=PREVIOUS_RATE_LIMIT_UTC+datetime.timedelta(minutes=20)
COUNT_SHA="39e44bf350b81d6ec3b3c1ad145548058977f5d5eff74bfcec1f19c2a51685ea"
BRIDGE_SHA="638d455c1fb236ec90dc8cd167591053436ea24c09f1509bff321eed8bc6ef52"
BRIDGE_RESPONSE_SHA="bfd93dc76442cb921d8c4a9b7d46c2e8dd9782eb39ece5e84cd3c9a0f4ef3ae8"
LIMIT=16*1024*1024
CODES={"LOCAL_FAIL","EXOFOP_IDENTITY_UNAVAILABLE","EXOFOP_MULTIPLE_OR_INVALID","DR2_PRIOR_REQUEST_SHA_MISMATCH","COOLDOWN_ACTIVE",
 "KEY_INVALID","ENCRYPTION_FAILED","BRIDGE_EXOFOP_DISAGREEMENT","JSON_INVALID","SOURCE_INCOMPLETE",
 "RATE_LIMIT","HTTP_AUTH","HTTP_SERVER","HTTP_OTHER","REDIRECT","TLS","TRANSPORT","TIMEOUT","SIZE_LIMIT","MEDIA_TYPE","TAP_STATUS","TAP_SCHEMA","TAP_DATATYPE","TAP_UNIT","VOTABLE_INVALID","XML_UNSAFE","ROW_SCOPE","BRIDGE_INCOMPLETE"}
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL"
        super().__init__(self.code)
def need(x,code):
    if not x:raise Gate(code)
def cooldown(now):
    need(now.tzinfo is not None and now>NOT_BEFORE,"COOLDOWN_ACTIVE")

def exofop_ids(data):
    q=g.json_data(data)
    need(isinstance(q,dict) and q.get("status")=="OK","EXOFOP_IDENTITY_UNAVAILABLE")
    need(type(q.get("num")) is int and q["num"]==1 and q.get("TIC")==str(g.TIC),"EXOFOP_MULTIPLE_OR_INVALID")
    need(isinstance(q.get("GaiaDR2"),str) and isinstance(q.get("GaiaDR3"),str),"EXOFOP_MULTIPLE_OR_INVALID")
    try:return g.exact_long(q["GaiaDR2"]),g.exact_long(q["GaiaDR3"])
    except g.Gate:raise Gate("EXOFOP_MULTIPLE_OR_INVALID") from None

def exact_bridge_params(dr2):
    # Reconstruct both exact earlier form payloads. COUNT request is hashed
    # locally only; it is never sent. Both previous receipts must match.
    base=" FROM gaiadr2.gaia_source AS d LEFT OUTER JOIN gaiadr3.dr2_neighbourhood AS n ON n.dr2_source_id=d.source_id WHERE d.source_id="+str(dr2)
    cq="SELECT d.source_id AS dr2_source_id,COUNT(n.dr3_source_id) AS candidate_count"+base+" GROUP BY d.source_id"
    bq="SELECT d.source_id AS dr2_source_id,n.dr3_source_id,n.angular_distance,n.magnitude_difference,n.proper_motion_propagation," \
       "d.ra AS dr2_ra,d.dec AS dr2_dec,d.ref_epoch AS dr2_ref_epoch,d.phot_g_mean_mag AS dr2_phot_g_mean_mag"+base
    def params(q):return {"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","MAXREC":"2","QUERY":q}
    def digest(p):return hashlib.sha256(urllib.parse.urlencode(p).encode("ascii")).hexdigest()
    a,b=params(cq),params(bq)
    need(digest(a)==COUNT_SHA and digest(b)==BRIDGE_SHA,"DR2_PRIOR_REQUEST_SHA_MISMATCH")
    return b

def transport(endpoint,params,media,deadline,c):
    need(endpoint==EXOFOP and params is None,"LOCAL_FAIL")
    left=deadline-time.monotonic();need(left>0,"TIMEOUT")
    body=None if params is None else urllib.parse.urlencode(params).encode("ascii")
    req=urllib.request.Request(endpoint,method="GET" if body is None else "POST",data=body,
        headers={"Accept":",".join(media),"Accept-Encoding":"identity","User-Agent":"SINTESYS-public-fixture-recovery/1",
                 **({"Content-Type":"application/x-www-form-urlencoded"} if body is not None else {})})
    op=urllib.request.build_opener(urllib.request.ProxyHandler({}),g.NoRedirect(),
        urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    c["official_requests"]+=1
    try:
        with op.open(req,timeout=min(45.,left)) as r:
            need(r.geturl()==endpoint,"REDIRECT")
            need(r.status==200,"HTTP_OTHER")
            need(r.headers.get_content_type() in media and r.headers.get("Content-Encoding","identity").lower()=="identity","MEDIA_TYPE")
            length=r.headers.get("Content-Length")
            if length is not None:need(length.isascii() and length.isdecimal() and int(length)<=LIMIT,"SIZE_LIMIT")
            data=r.read(LIMIT+1)
            need(len(data)<=LIMIT,"SIZE_LIMIT")
            need(length is None or len(data)==int(length),"TRANSPORT")
            need(time.monotonic()<=deadline,"TIMEOUT")
            c["verified_response_receipts"].append({"provider":"EXOFOP_PUBLIC_LOOKUP",
                "request_sha256":hashlib.sha256(endpoint.encode("ascii") if body is None else body).hexdigest(),
                "response_sha256":hashlib.sha256(data).hexdigest(),"response_bytes":len(data),"http_status":200})
            return data
    except urllib.error.HTTPError as e:
        try:
            if e.code in (429,503):
                c["retry_after_header_present"]=bool(e.headers.get("Retry-After"))
                raise Gate("RATE_LIMIT") from None
            if e.code in (401,403):raise Gate("HTTP_AUTH") from None
            if 500<=e.code<600:raise Gate("HTTP_SERVER") from None
            raise Gate("HTTP_OTHER") from None
        finally:e.close()
    except (TimeoutError,socket.timeout):raise Gate("TIMEOUT") from None
    except ssl.SSLError:raise Gate("TLS") from None
    except urllib.error.URLError as e:
        if isinstance(e.reason,ssl.SSLError):raise Gate("TLS") from None
        if isinstance(e.reason,(TimeoutError,socket.timeout)):raise Gate("TIMEOUT") from None
        raise Gate("TRANSPORT") from None

OPENSSL="/usr/bin/openssl"
DOMAIN=b"SINTESYS_ASSOCIATION_RECEIPT_V1\0"
# Binary, fixed network byte order. No textual scientific source output.
# u64 TIC, DR2, DR3, UTC epoch seconds, u8 historical raw equality;
# SHA-256 ExoFOP raw, ESA raw, prior COUNT form, prior full form, old ESA raw.
RECEIPT=struct.Struct(">QQQQB32s32s32s32s32s")
KEY_SHA="128ef6785299e8cfbc9b33817505df55dff70986c22bcd253e9f5d8b59eaa54b"
def public_key():
    key=BASE/"association_public.pem"
    need(sha_file(key)==KEY_SHA,"KEY_INVALID")
    p=subprocess.run([OPENSSL,"pkey","-pubin","-in",str(key),"-text","-noout"],capture_output=True,timeout=10)
    need(p.returncode==0 and p.stdout.startswith(b"Public-Key: (4096 bit)\n"),"KEY_INVALID")
    return key

def encrypt_receipt(key,payload):
    need(len(payload)==len(DOMAIN)+RECEIPT.size and len(payload)<=446,"ENCRYPTION_FAILED")
    p=subprocess.run([OPENSSL,"pkeyutl","-encrypt","-pubin","-inkey",str(key),
        "-pkeyopt","rsa_padding_mode:oaep","-pkeyopt","rsa_oaep_md:sha256","-pkeyopt","rsa_mgf1_md:sha256"],
        input=payload,capture_output=True,timeout=10)
    need(p.returncode==0 and len(p.stdout)==512,"ENCRYPTION_FAILED")
    return p.stdout

def counters():
    c=g.counters()
    c.update(scope="FIXED_PUBLIC_FIXTURE_ASSOCIATION_RECOVERY_ONLY",
        cooldown_elapsed=False,exofop_positive_link=False,prior_dr2_count_and_bridge_request_sha_verified=False,
        previous_bridge_response_bytes_equal=None,previous_raw_candidate_identity_proven=False,
        fresh_complete_bridge_candidate_count=None,exofop_candidate_agrees_with_fresh_bridge=False,
        encrypted_association_receipt_b64=None,encrypted_association_receipt_sha256=None,
        esa_source_rows_requested=0,cds_source_queries=0,full_esa_chain_repeated=False,
        exact_public_fits_identity_pre_post_verified=False)
    return c

def conduct(c,deadline,key,now):
    cooldown(now);c["cooldown_elapsed"]=True
    data=transport(EXOFOP,None,("application/json","text/json","text/plain"),deadline,c)
    dr2,exofop_candidate=exofop_ids(data);c["exofop_positive_link"]=True
    params=exact_bridge_params(dr2);c["prior_dr2_count_and_bridge_request_sha_verified"]=True
    raw=g.post(g.ESA,params,("application/x-votable+xml","text/xml","application/xml"),deadline,c)
    response_sha=hashlib.sha256(raw).hexdigest()
    rows,fields=g.votable(raw,g.BRIDGE_NAMES)
    bridge=g.bridge_result(rows,fields,dr2,1)
    c["fresh_complete_bridge_candidate_count"]=len(bridge);c["bridge_complete"]=True;c["candidate_count"]=1
    equal=response_sha==BRIDGE_RESPONSE_SHA
    c["previous_bridge_response_bytes_equal"]=equal
    c["previous_raw_candidate_identity_proven"]=equal
    candidate=g.exact_long(bridge[0]["dr3_source_id"])
    need(candidate==exofop_candidate,"BRIDGE_EXOFOP_DISAGREEMENT")
    c["exofop_candidate_agrees_with_fresh_bridge"]=True
    # now is run UTC start, not an asserted provider measurement epoch.
    payload=DOMAIN+RECEIPT.pack(g.TIC,dr2,candidate,int(now.timestamp()),int(equal),
        hashlib.sha256(data).digest(),bytes.fromhex(response_sha),bytes.fromhex(COUNT_SHA),
        bytes.fromhex(BRIDGE_SHA),bytes.fromhex(BRIDGE_RESPONSE_SHA))
    sealed=encrypt_receipt(key,payload)
    c["encrypted_association_receipt_b64"]=base64.b64encode(sealed).decode("ascii")
    c["encrypted_association_receipt_sha256"]=hashlib.sha256(sealed).hexdigest()
    c["outcome"]="ASSOCIATION_VERIFIED_ENCRYPTED_RECEIPT"

BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]

def sha_file(p):
    need(p.is_file() and not p.is_symlink(),"LOCAL_FAIL")
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def git(*args):
    x=subprocess.run(["git",*args],cwd=ROOT,capture_output=True,timeout=10)
    need(x.returncode==0,"LOCAL_FAIL");return x.stdout
def live_guard():
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective"
         and os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals"
         and os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    marker=BASE/"LIVE-ONCE-ASSOCIATION.json"
    need(marker.is_file() and not marker.is_symlink(),"LOCAL_FAIL")
    z=json.loads(marker.read_text())
    need(set(z)=={"synthetic_sha","synthetic_run_id","synthetic_workflow_id","manifest_sha256"},"LOCAL_FAIL")
    p=z["synthetic_sha"];h=os.environ["GITHUB_SHA"]
    need(re.fullmatch(r"[a-f0-9]{40}",p) and re.fullmatch(r"[a-f0-9]{40}",h) and p!=h
         and all(type(z[k]) is int and z[k]>0 for k in ("synthetic_run_id","synthetic_workflow_id"))
         and z["manifest_sha256"]==sha_file(BASE/"SHA256SUMS.txt"),"LOCAL_FAIL")
    event=json.loads(pathlib.Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    need(event["before"]==p and event["after"]==h and event["ref"]==os.environ["GITHUB_REF"]
         and not event.get("forced",True) and len(event["commits"])==1 and event["commits"][0]["id"]==h,"LOCAL_FAIL")
    need(git("rev-parse","HEAD").decode().strip()==h,"LOCAL_FAIL")
    parents=[line[7:] for line in git("cat-file","-p",h).split(b"\n\n",1)[0].splitlines() if line.startswith(b"parent ")]
    need(parents==[p.encode("ascii")],"LOCAL_FAIL")
    trigger=str(marker.relative_to(ROOT))
    need(git("diff","--name-status","--no-renames",p,h,"--").decode().splitlines()==["A\t"+trigger],"LOCAL_FAIL")
    return z

def main():
    p=argparse.ArgumentParser();p.add_argument("--live",action="store_true",required=True);p.parse_args()
    c=counters()
    try:
        live_guard()
        key=public_key()
        # Prove the pinned key can encrypt a non-secret fixture before traffic.
        encrypt_receipt(key,DOMAIN+bytes(RECEIPT.size))
        g.fixture_proof()
        try:conduct(c,time.monotonic()+110,key,datetime.datetime.now(datetime.timezone.utc))
        finally:
            g.fixture_proof();c["exact_public_fits_identity_pre_post_verified"]=True
    except (Gate,g.Gate) as e:c["outcome"]=e.code if e.code in CODES|g.CODES else "LOCAL_FAIL"
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"]=="ASSOCIATION_VERIFIED_ENCRYPTED_RECEIPT" else 1
if __name__=="__main__":raise SystemExit(main())
