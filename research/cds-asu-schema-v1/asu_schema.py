"""One documented official CDS ASU metadata request. No source query."""
import argparse,hashlib,json,pathlib,socket,ssl,sys,time,urllib.error,urllib.request,xml.etree.ElementTree as ET
BASE=pathlib.Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"cds-gaia-schema-v1"))
import cds_schema as cds
g=cds.g
ASU="https://vizier.cds.unistra.fr/viz-bin/votable"
# Bare -meta.all is the documented no-actual-query mode.
BODY=b"-source=I%2F355%2Fgaiadr3&-meta.all&-meta.max=2"
MEDIA=("application/x-votable+xml","text/xml","application/xml")

def counters():
    c=cds.counters()
    c["scope"]="CDS_ASU_GAIA_DR3_TARGET_FREE_METADATA_ONLY"
    c["source_queries"]=0
    return c

def fetch(c,deadline):
    left=deadline-time.monotonic();g.need(left>0,"TIMEOUT")
    req=urllib.request.Request(ASU,method="POST",data=BODY,
        headers={"Accept":",".join(MEDIA),"Accept-Encoding":"identity","Content-Type":"application/x-www-form-urlencoded",
                 "User-Agent":"SINTESYS-public-fixture-research/1"})
    op=urllib.request.build_opener(urllib.request.ProxyHandler({}),g.NoRedirect(),
        urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    c["official_requests"]+=1
    try:
        with op.open(req,timeout=min(45.,left)) as r:
            g.need(r.geturl()==ASU,"REDIRECT");g.need(r.status==200,"HTTP_OTHER")
            g.need(r.headers.get_content_type() in MEDIA and r.headers.get("Content-Encoding","identity").lower()=="identity","MEDIA_TYPE")
            length=r.headers.get("Content-Length")
            if length is not None:g.need(length.isascii() and length.isdecimal() and int(length)<=g.LIMIT,"SIZE_LIMIT")
            data=r.read(g.LIMIT+1)
            g.need(len(data)<=g.LIMIT,"SIZE_LIMIT")
            g.need(length is None or len(data)==int(length),"TRANSPORT")
            g.need(time.monotonic()<=deadline,"TIMEOUT")
            c["verified_response_receipts"].append({"provider":"CDS_ASU_VIZIER","request_sha256":hashlib.sha256(BODY).hexdigest(),
                "response_sha256":hashlib.sha256(data).hexdigest(),"response_bytes":len(data),"http_status":200})
            return data
    except urllib.error.HTTPError as e:
        try:
            if e.code in (429,503):
                c["retry_after_header_present"]=bool(e.headers.get("Retry-After"))
                raise g.Gate("RATE_LIMIT") from None
            if e.code in (401,403):raise g.Gate("HTTP_AUTH") from None
            if 500<=e.code<600:raise g.Gate("HTTP_SERVER") from None
            raise g.Gate("HTTP_OTHER") from None
        finally:e.close()
    except (TimeoutError,socket.timeout):raise g.Gate("TIMEOUT") from None
    except ssl.SSLError:raise g.Gate("TLS") from None
    except urllib.error.URLError as e:
        if isinstance(e.reason,ssl.SSLError):raise g.Gate("TLS") from None
        if isinstance(e.reason,(TimeoutError,socket.timeout)):raise g.Gate("TIMEOUT") from None
        raise g.Gate("TRANSPORT") from None

class AsuGate(g.Gate):
    def __init__(self,code):
        self.code=code if code in {"ASU_DATA_FORBIDDEN","ASU_STATUS","ASU_TABLE","ASU_SCHEMA"} else "LOCAL_FAIL"
        Exception.__init__(self,self.code)

def need(x,code):
    if not x:
        if code.startswith("ASU_"):raise AsuGate(code)
        raise g.Gate(code)

def tag(x):return x.tag.rsplit("}",1)[-1]

def metadata(data,c):
    # ASU is not TAP; never invent a QUERY_STATUS or wrap its response as TAP.
    need(len(data)<=g.LIMIT and b"\0" not in data and b"<!DOCTYPE" not in data.upper() and b"<!ENTITY" not in data.upper(),"XML_UNSAFE")
    try:root=ET.fromstring(data.decode("utf-8-sig"))
    except (ValueError,UnicodeError,ET.ParseError):raise g.Gate("VOTABLE_INVALID") from None
    need(tag(root)=="VOTABLE","VOTABLE_INVALID")
    # Independent row prohibition; do not inspect or count any source rows.
    need(not any(tag(n) in ("DATA","TABLEDATA","TR","TD","BINARY","BINARY2","FITS","STREAM") for n in root.iter()),"ASU_DATA_FORBIDDEN")
    for n in root.iter():
        if tag(n) in ("ERROR","WARNING"):raise AsuGate("ASU_STATUS")
        if tag(n)=="INFO":
            key=n.get("name","").strip().lower();value=n.get("value","").strip().upper()
            need(key and not ("error" in key or "warn" in key or "overflow" in key),"ASU_STATUS")
            need(value not in ("ERROR","OVERFLOW","WARNING","FAIL","FAILED"),"ASU_STATUS")
            if key in ("status","query_status"):need(value=="OK","ASU_STATUS")
    resources=g.children(root,"RESOURCE")
    need(len(resources)==1 and len([n for n in root.iter() if tag(n)=="RESOURCE"])==1,"VOTABLE_INVALID")
    res=resources[0]
    need(res.get("type") in (None,"meta","results"),"VOTABLE_INVALID")
    table=g.one(res,"TABLE")
    need(len([n for n in root.iter() if tag(n)=="TABLE"])==1 and table.get("name")==cds.TABLE,"ASU_TABLE")
    need(table.get("nrows") in (None,"0"),"ASU_DATA_FORBIDDEN")
    c["table_identity_verified"]=True
    need(len(g.children(table,"FIELD"))==len([n for n in root.iter() if tag(n)=="FIELD"]),"ASU_SCHEMA")
    seen=set();verified=set()
    for f in g.children(table,"FIELD"):
        name=f.get("name")
        need(isinstance(name,str) and bool(name.strip()) and name.casefold() not in seen,"ASU_SCHEMA")
        seen.add(name.casefold())
        if name in cds.MAPPING:
            g.xtype(f);cds.declaration(name,f.get("datatype"),f.get("unit"));verified.add(name)
    need(len(seen)>0 and verified==set(cds.MAPPING),"ASU_SCHEMA")
    c["metadata_count"]=len(seen);c["metadata_fields_verified"]=len(verified)
    c["schema_complete"]=True;c["outcome"]="CDS_ASU_DOCUMENTED_SCHEMA_VERIFIED_NO_SOURCE_ROWS"

def conduct(c,deadline):
    metadata(fetch(c,deadline),c)

def live_guard():
    before=g.BASE;g.BASE=BASE
    try:return g.live_guard()
    finally:g.BASE=before

def main():
    parser=argparse.ArgumentParser();parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c=counters()
    try:
        live_guard()
        conduct(c,time.monotonic()+50)
    except g.Gate as e:c["outcome"]=e.code
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["schema_complete"] else 1
if __name__=="__main__":raise SystemExit(main())
