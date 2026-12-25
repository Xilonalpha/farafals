"""Metadata-only classification of the exact preceding ESA TAP_STATUS response class.
Reuses pinned original query, transport and parser; no source lookup, no TIC request.
"""
import argparse
import hashlib
import json
import os
import pathlib
import re
import subprocess
import time
import urllib.parse
import xml.etree.ElementTree as ET

import public_gaia_proof as g

BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
CODES={"LOCAL_FAIL","XML_UNSAFE","VOTABLE_INVALID","RESULT_RESOURCE_MISSING_OR_MULTIPLE","STATUS_ERROR",
       "STATUS_OVERFLOW","STATUS_ERROR_AND_OVERFLOW","STATUS_MISSING","STATUS_OTHER","STATUS_PRE_TABLE_LAYOUT",
       "STATUS_OK","TAP_SCHEMA","TAP_DATATYPE","TAP_UNIT","TAP_STATUS","METADATA_SCHEMA_PASS",
       "RATE_LIMIT","HTTP_AUTH","HTTP_SERVER","HTTP_OTHER","REDIRECT","TLS","TRANSPORT","TIMEOUT","SIZE_LIMIT","MEDIA_TYPE"}

def error_family(text):
    """Fixed message categories only. No raw provider text ever emitted."""
    low=text.lower()
    if not low.strip():return "NO_MESSAGE"
    # This is coarse text classification, not a diagnosis of the cause.
    if re.search(r"\b(?:rate.limit|too many requests|quota|throttl)",low):return "RATE_OR_QUOTA_WORDING"
    if re.search(r"\b(?:timeout|time.out|timed out|time limit)\b",low):return "TIMEOUT_WORDING"
    if re.search(r"\b(?:overflow|maxrec|row limit|too many rows)\b",low):return "ROW_LIMIT_WORDING"
    if re.search(r"\b(?:unknown|no such|unrecognized|not found|does not exist|not exist|not available)\b.{0,60}\bcolumn\b|\bcolumn\b.{0,60}\b(?:not found|does not exist|unknown|not exist)\b",low,re.DOTALL):return "COLUMN_WORDING"
    if re.search(r"\b(?:unknown|no such|unrecognized|not found|does not exist|not exist|not available)\b.{0,60}\btable\b|\btable\b.{0,60}\b(?:not found|does not exist|unknown|not exist)\b",low,re.DOTALL):return "TABLE_WORDING"
    if re.search(r"\b(?:parse|parsing|parser|syntax|unexpected token|encountered|invalid query)\b",low):return "QUERY_PARSE_WORDING"
    if re.search(r"\b(?:permission|unauthorized|forbidden|not authorized|access denied)\b",low):return "AUTHORIZATION_WORDING"
    return "OTHER_MESSAGE"

def report():
    return {"scope":"EXACT_PRIOR_ESA_METADATA_QUERY_STATUS_DIAGNOSTIC_ONLY","official_requests":0,
        "retry_after_header_present":False,"verified_response_receipts":[],
        "expected_metadata_fields":41,"source_rows_requested":0,"target_lookups":0,
        "results_resources":None,"direct_tables":None,"status_elements":None,
        "status_ok":None,"status_error":None,"status_overflow":None,"status_other":None,
        "status_pre_table":None,"status_post_table":None,"status_nested":None,
        "status_text_families":None,"original_status_predicate_satisfied":None,
        "metadata_rows_parsed":None,"metadata_fields_verified":0,
        "scientific_source_qualification":False,"fap":None,"fpp":None,"nfpp":None,"outcome":"LOCAL_FAIL"}
def inspect(data,c):
    if b"\0" in data or b"<!DOCTYPE" in data.upper() or b"<!ENTITY" in data.upper():
        return "XML_UNSAFE"
    try:root=ET.fromstring(data.decode("utf-8-sig"))
    except (ValueError,UnicodeError,ET.ParseError):return "VOTABLE_INVALID"
    if root.tag.rsplit("}",1)[-1]!="VOTABLE":return "VOTABLE_INVALID"
    resources=[r for r in g.children(root,"RESOURCE") if r.get("type")=="results"]
    c["results_resources"]=len(resources)
    if len(resources)!=1:return "RESULT_RESOURCE_MISSING_OR_MULTIPLE"
    r=resources[0]
    tables=g.children(r,"TABLE");c["direct_tables"]=len(tables)
    statuses=[x for x in r.iter() if x.tag.rsplit("}",1)[-1]=="INFO" and x.get("name")=="QUERY_STATUS"]
    direct=[x for x in r if x.tag.rsplit("}",1)[-1]=="INFO" and x.get("name")=="QUERY_STATUS"]
    values=[x.get("value") for x in statuses]
    c["status_elements"]=len(values);c["status_ok"]=values.count("OK");c["status_error"]=values.count("ERROR")
    c["status_overflow"]=values.count("OVERFLOW");c["status_other"]=len(values)-c["status_ok"]-c["status_error"]-c["status_overflow"]
    c["status_nested"]=len(statuses)-len(direct)
    c["status_text_families"]=sorted({error_family("".join(x.itertext())) for x in statuses if x.get("value")!="OK"})
    pre=[];post=[]
    if len(tables)==1:
        table=tables[0];past=False
        for x in r:
            if x is table:past=True
            elif x in direct:
                (post if past else pre).append(x.get("value"))
        c["status_pre_table"]=len(pre);c["status_post_table"]=len(post)
    c["original_status_predicate_satisfied"]=bool(values and all(v=="OK" for v in values) and len(tables)==1 and pre==["OK"])
    if c["status_error"] and c["status_overflow"]:return "STATUS_ERROR_AND_OVERFLOW"
    if c["status_error"]:return "STATUS_ERROR"
    if c["status_overflow"]:return "STATUS_OVERFLOW"
    if not values:return "STATUS_MISSING"
    if c["status_other"]:return "STATUS_OTHER"
    if len(tables)!=1:return "VOTABLE_INVALID"
    if pre!=["OK"]:return "STATUS_PRE_TABLE_LAYOUT"
    return "STATUS_OK"

def conduct(c,deadline):
    # The sole query is byte-equivalent to the prior failed metadata request:
    # same endpoint, form keys/order/values, fixed query builder and MAXREC.
    n=sum(map(len,g.TABLES.values()))
    g.need(n==41,"LOCAL_FAIL")
    params={"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","MAXREC":str(n),"QUERY":g.metadata_query()}
    body=urllib.parse.urlencode(params).encode("ascii")
    g.need(hashlib.sha256(body).hexdigest()=="1e00a5676e8b69547754c5ac82d6c61f0d264725b2ab17a989d3648d8a6c847d","LOCAL_FAIL")
    data=g.post(g.ESA,params,("application/x-votable+xml","text/xml","application/xml"),deadline,c)
    status=inspect(data,c)
    c["outcome"]=status
    if status!="STATUS_OK":return
    rows,fields=g.votable(data,("table_name","column_name","datatype","unit"))
    c["metadata_rows_parsed"]=len(rows)
    g.need(all(fields[k].get("datatype") in ("char","unicodeChar") for k in fields),"TAP_DATATYPE")
    g.metadata(rows)
    c["metadata_fields_verified"]=n
    c["outcome"]="METADATA_SCHEMA_PASS"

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
    marker=BASE/"LIVE-ONCE-STATUS.json"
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
    c=report()
    try:
        live_guard()
        conduct(c,time.monotonic()+60)
    except g.Gate as e:c["outcome"]=e.code if e.code in CODES else "LOCAL_FAIL"
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"]=="METADATA_SCHEMA_PASS" else 1
if __name__=="__main__":raise SystemExit(main())
