#!/usr/bin/env python3
"""Metadata-only feasibility; does not execute TAP or retrieve a Gaia source."""
import argparse, hashlib, io, json, os, re, ssl, subprocess, sys
import urllib.request, urllib.error, socket
import xml.etree.ElementTree as ET
from pathlib import Path
BASE=Path(__file__).resolve().parent
URL="https://mast.stsci.edu/vo-tap/api/v0.1/gaiadr3/tables"
LIMIT=16*1024*1024
VOSI="http://www.ivoa.net/xml/VOSITables/v1.0"
VS="http://www.ivoa.net/xml/VODataService/v1.1"
XSI="http://www.w3.org/2001/XMLSchema-instance"
TABLE="gaiadr3.gaia_source"
# Only exact names and documented equivalent or non-narrowing representations.
FIELDS={}
def group(names,types,units):
    for name in names.split():
        assert name not in FIELDS
        FIELDS[name]=(types,units)
DIM={"","1"}
DOUBLE={"double","DOUBLE","adql:DOUBLE"}
REAL=DOUBLE|{"float","REAL","adql:REAL"}
LONG={"long","BIGINT","adql:BIGINT"}
MASK={"unsignedByte","short","int","long","SMALLINT","INTEGER","BIGINT","adql:SMALLINT","adql:INTEGER","adql:BIGINT"}
PM={"mas/yr","mas/a","mas.yr**-1","mas.a**-1","mas yr-1","mas yr**-1","mas yr^-1"}
RV={"km/s","km.s**-1","km s-1","km s**-1","km s^-1"}
FLUX={"electron/s","electrons/s","electron.s**-1","electron s-1","electron s**-1","e-/s","e- s-1" ,"e- s**-1","e-.s**-1","electron s^-1","e- s^-1","\"electron\".s**-1"}
group("source_id",LONG,DIM)
group("ra dec",DOUBLE,{"deg"})
group("ref_epoch",DOUBLE,{"yr","a"})
group("pmra pmdec",DOUBLE,PM)
group("parallax",DOUBLE,{"mas"})
group("radial_velocity radial_velocity_error",REAL,RV)
group("ra_error dec_error parallax_error",REAL,{"mas"})
group("pmra_error pmdec_error",REAL,PM)
group("ra_dec_corr ra_parallax_corr ra_pmra_corr ra_pmdec_corr dec_parallax_corr dec_pmra_corr dec_pmdec_corr parallax_pmra_corr parallax_pmdec_corr pmra_pmdec_corr",REAL,DIM)
group("phot_g_mean_flux phot_bp_mean_flux phot_rp_mean_flux",DOUBLE,FLUX)
group("phot_g_mean_flux_error phot_bp_mean_flux_error phot_rp_mean_flux_error",REAL,FLUX)
group("phot_g_mean_mag phot_bp_mean_mag phot_rp_mean_mag",REAL,{"mag"})
group("astrometric_params_solved",MASK,DIM)
group("duplicated_source",{"boolean","BOOLEAN","adql:BOOLEAN"},DIM)
group("ruwe phot_bp_rp_excess_factor",REAL,DIM)
CODES={"LOCAL_FAIL","REDIRECT","RATE_LIMIT","HTTP_404","HTTP_AUTH","HTTP_SERVER","HTTP_OTHER","TIMEOUT","TLS","TRANSPORT","SIZE_LIMIT","MEDIA_TYPE","XML_UNSAFE","XML_INVALID","UNSOLICITED_ROW_CONTAINER","TABLE_IDENTITY","COLUMN_DUPLICATE","REQUIRED_FIELD_MISSING","DATATYPE_INVALID","UNIT_INVALID"}
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL"
        super().__init__(self.code)
def need(x,code):
    if not x: raise Gate(code)
def sha(p):
    with p.open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
def live_guard():
    """Only a new one-file trigger push after the exact synthetic commit."""
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective" and
         os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals" and
         os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    t=BASE/"LIVE-ONCE-VOSI.json"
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






class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs): raise Gate("REDIRECT")
def response_bytes(response):
    need(response.status==200,"HTTP_OTHER")
    need(response.headers.get_content_type() in ("application/xml","text/xml"),"MEDIA_TYPE")
    need(response.headers.get("Content-Encoding","identity").lower()=="identity","MEDIA_TYPE")
    length=response.headers.get("Content-Length")
    if length is not None:
        need(length.isascii() and length.isdecimal() and int(length)<=LIMIT,"SIZE_LIMIT")
    data=response.read(LIMIT+1)
    need(len(data)<=LIMIT,"SIZE_LIMIT")
    need(length is None or len(data)==int(length),"TRANSPORT")
    return data
def classify_http(code):
    if code==429:return "RATE_LIMIT"
    if code==404:return "HTTP_404"
    if code in (401,403):return "HTTP_AUTH"
    if 300<=code<400:return "REDIRECT"
    if 500<=code<600:return "HTTP_SERVER"
    return "HTTP_OTHER"
def fetch():
    # Disable ambient proxy discovery, redirects, cookies and auth handlers.
    op=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect(),urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    req=urllib.request.Request(URL,method="GET",headers={"Accept":"application/xml, text/xml","Accept-Encoding":"identity","User-Agent":"SINTESYS-research-schema-feasibility/1"})
    try:
        with op.open(req,timeout=25) as response:
            need(response.geturl()==URL,"REDIRECT")
            return response_bytes(response)
    except urllib.error.HTTPError as e:
        try: raise Gate(classify_http(e.code)) from None
        finally: e.close()
    except (TimeoutError,socket.timeout): raise Gate("TIMEOUT") from None
    except ssl.SSLError: raise Gate("TLS") from None
    except urllib.error.URLError as e:
        if isinstance(e.reason,ssl.SSLError): raise Gate("TLS") from None
        if isinstance(e.reason,(TimeoutError,socket.timeout)): raise Gate("TIMEOUT") from None
        raise Gate("TRANSPORT") from None
def children(node,name):
    return [c for c in node if c.tag in (name,"{"+VS+"}"+name,"{"+VOSI+"}"+name)]
def scalar(node,name,required=True):
    items=children(node,name)
    need(len(items)==1 or (not items and not required),"XML_INVALID")
    if not items: return ""
    need(len(items[0])==0,"XML_INVALID")
    return (items[0].text or "").strip()
def schema(data,counts):
    # Reject DTD/entity declarations and NUL/alternate-encoding trickery.
    need(b"\0" not in data and b"<!DOCTYPE" not in data.upper() and b"<!ENTITY" not in data.upper(),"XML_UNSAFE")
    try:
        text=data.decode("utf-8-sig",errors="strict")
        # Preserve in-scope namespaces for the QName-valued xsi:type attribute.
        # Reject any unsolicited VOTable row-bearing structures at any depth,
        # regardless of namespace or case, before metadata extraction.
        context=[{}]; pending={}; resolved_types={}
        parser=ET.iterparse(io.StringIO(text),events=("start-ns","start","end"))
        for event,item in parser:
            if event=="start-ns":
                prefix,uri=item
                pending[prefix]=uri
            elif event=="start":
                ns={**context[-1],**pending};pending.clear();context.append(ns)
                local=item.tag.rsplit("}",1)[-1].upper()
                need(local not in {"DATA","TABLEDATA","TR","TD","BINARY","BINARY2","FITS","STREAM","VOTABLE"},"UNSOLICITED_ROW_CONTAINER")
                if local=="DATATYPE":
                    value=item.get("{"+XSI+"}type")
                    if value is not None:
                        parts=value.split(":")
                        need(len(parts) in (1,2) and all(re.fullmatch(r"[A-Za-z_][A-Za-z0-9_.-]*",p) for p in parts),"DATATYPE_INVALID")
                        prefix=parts[0] if len(parts)==2 else ""
                        need(ns.get(prefix)==VS and parts[-1] in ("TAPType","VOTableType"),"DATATYPE_INVALID")
                        resolved_types[item]=parts[-1]
            else: context.pop()
        root=parser.root
    except (ValueError,UnicodeError,ET.ParseError): raise Gate("XML_INVALID") from None
    need(root.tag=="{"+VOSI+"}tableset","XML_INVALID")
    tables=[]
    for sc in children(root,"schema"):
        s=scalar(sc,"name").lower()
        for table in children(sc,"table"):
            name=scalar(table,"name").lower()
            if s=="gaiadr3" and name in (TABLE,"gaia_source"): tables.append(table)
    need(len(tables)==1,"TABLE_IDENTITY")
    counts["exact_table_verified"]=1
    cols={}
    for col in children(tables[0],"column"):
        name=scalar(col,"name").lower()
        need(name not in cols,"COLUMN_DUPLICATE")
        cols[name]=col
    counts["required_fields_present"]=sum(name in cols for name in FIELDS)
    need(counts["required_fields_present"]==len(FIELDS),"REQUIRED_FIELD_MISSING")
    for name,(types,units) in FIELDS.items():
        col=cols[name]
        dt=children(col,"dataType")
        need(len(dt)==1 and len(dt[0])==0,"DATATYPE_INVALID")
        d=dt[0]
        # Arrays or extended/nonstandard types do not qualify. TAPType size may
        # only qualify as scalar size 1; skip no declaration silently.
        need(d.get("arraysize","1")=="1" and d.get("size","1")=="1" and not d.get("extendedType") and not d.get("extendedSchema"),"DATATYPE_INVALID")
        kind=resolved_types.get(d,"")
        need(kind in ("","TAPType","VOTableType"),"DATATYPE_INVALID")
        declared=(d.text or "").strip()
        need(declared in types,"DATATYPE_INVALID")
        if kind=="TAPType": need(declared in {"BIGINT","DOUBLE","REAL","SMALLINT","INTEGER","BOOLEAN"},"DATATYPE_INVALID")
        if kind=="VOTableType": need(declared in {"long","double","float","unsignedByte","short","int","boolean"},"DATATYPE_INVALID")
        counts["required_datatypes_verified"]+=1
        if name=="source_id":counts["source_id_exact_64bit_integer_declared"]=1
        unit=scalar(col,"unit",False)
        need(unit in units,"UNIT_INVALID")
        counts["required_units_verified"]+=1
    counts["metadata_schema_compatible"]=1
def counters():
    return dict(official_metadata_requests=0,exact_table_verified=0,required_fields_total=len(FIELDS),required_fields_present=None,required_datatypes_verified=0,source_id_exact_64bit_integer_declared=0,required_units_verified=0,metadata_schema_compatible=0)
def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--live",action="store_true",required=True)
    parser.parse_args()
    c=counters(); outcome="LOCAL_FAIL"
    try:
        live_guard()
        c["official_metadata_requests"]=1
        schema(fetch(),c)
        outcome="SCHEMA_PASS"
    except Gate as e: outcome=e.code
    except Exception: outcome="LOCAL_FAIL"
    # All source row and query operations are structurally absent. No raw text,
    # URL errors, XML, target or identity data is written to logs/artifacts.
    print(json.dumps({"scope":"METADATA_ONLY","outcome":outcome,"source_rows_requested":0,"fpp_nfpp_calibrated":False,**c},sort_keys=True))
    return 0 if outcome=="SCHEMA_PASS" else 1
if __name__=="__main__":sys.exit(main())
