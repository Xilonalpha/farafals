"""Fixed public archived TIC fixture: official MAST TIC and ESA Gaia DR3 candidate metadata.
Research-only. No target parameter, protected roster, FAP/FPP, photometry, or publication.
"""
import argparse
import hashlib
import subprocess
import base64
import json
import math
import os
import pathlib
import re
import ssl
import struct
import time
import urllib.parse
import urllib.request
import urllib.error
import xml.etree.ElementTree as ET
import socket

TIC=150428135
MAST="https://mast.stsci.edu/api/v0/invoke"
ESA="https://gea.esac.esa.int/tap-server/tap/sync"
LIMIT=16*1024*1024
CODES={"LOCAL_FAIL","RATE_LIMIT","HTTP_AUTH","HTTP_SERVER","HTTP_OTHER","REDIRECT","TLS","TRANSPORT","TIMEOUT",
       "SIZE_LIMIT","MEDIA_TYPE","JSON_INVALID","TIC_IDENTITY","TIC_DR2_UNAVAILABLE","XML_UNSAFE","VOTABLE_INVALID",
       "TAP_STATUS","TAP_SCHEMA","TAP_DATATYPE","TAP_UNIT","ROW_SCOPE","BRIDGE_INCOMPLETE","SOURCE_INCOMPLETE",
       "DR2_MISSING","NO_CATALOGUE_LINK"}
class Gate(Exception):
    def __init__(self,code):
        self.code=code if code in CODES else "LOCAL_FAIL"
        super().__init__(self.code)
def need(x,code):
    if not x:raise Gate(code)
def exact_long(x):
    if isinstance(x,int) and not isinstance(x,bool):x=str(x)
    need(isinstance(x,str) and re.fullmatch(r"[1-9][0-9]*",x) and len(x)<=19 and int(x)<=2**63-1,"ROW_SCOPE")
    return int(x)
def finite(x):
    return isinstance(x,(int,float)) and not isinstance(x,bool) and math.isfinite(x)
def json_data(data):
    def pairs(xs):
        d={}
        for k,v in xs:
            need(k not in d,"JSON_INVALID");d[k]=v
        return d
    try:return json.loads(data,object_pairs_hook=pairs,parse_constant=lambda _:(_ for _ in ()).throw(Gate("JSON_INVALID")))
    except (ValueError,TypeError,UnicodeError):raise Gate("JSON_INVALID") from None
def tic_reference(data):
    obj=json_data(data)
    need(obj["status"]=="COMPLETE" and obj["paging"]["pagesFiltered"]==1 and obj["paging"]["rowsFiltered"]==1
         and obj["paging"]["rows"]==1 and len(obj["data"])==1,"TIC_IDENTITY")
    row=obj["data"][0]
    need(exact_long(row["ID"])==TIC and isinstance(row["version"],str) and re.fullmatch(r"\d{8}",row["version"]),"TIC_IDENTITY")
    field_rows=obj["fields"]
    need(isinstance(field_rows,list) and all(isinstance(x,dict) and isinstance(x.get("name"),str)
         and isinstance(x.get("type"),str) for x in field_rows),"TIC_IDENTITY")
    fields={x["name"]:x["type"] for x in field_rows}
    need(len(fields)==len(field_rows),"TIC_IDENTITY")
    need(fields.get("ID")=="string" and fields.get("GAIA")=="string" and fields.get("version")=="string","TIC_IDENTITY")
    need(isinstance(row["GAIA"],str) and row["GAIA"],"TIC_DR2_UNAVAILABLE")
    return exact_long(row["GAIA"]),row.get("disposition") is not None or row.get("duplicate_id") not in (None,"")

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):raise Gate("REDIRECT")
def post(endpoint,params,media,deadline,c):
    need(endpoint in (MAST,ESA),"LOCAL_FAIL")
    left=deadline-time.monotonic();need(left>0,"TIMEOUT")
    body=urllib.parse.urlencode(params).encode("ascii")
    req=urllib.request.Request(endpoint,method="POST",data=body,
        headers={"Accept":",".join(media),"Accept-Encoding":"identity","Content-Type":"application/x-www-form-urlencoded",
                 "User-Agent":"SINTESYS-public-fixture-research/1"})
    op=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect(),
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
            c["verified_response_receipts"].append({"provider":"MAST_TIC" if endpoint==MAST else "ESA_DR3_TAP",
                "request_sha256":hashlib.sha256(body).hexdigest(),"response_sha256":hashlib.sha256(data).hexdigest(),
                "response_bytes":len(data),"http_status":200})
            return data
    except urllib.error.HTTPError as e:
        try:
            if e.code in (429,503):
                c["retry_after_header_present"]=bool(e.headers.get("Retry-After"))
                # No in-run retry. Any future request must respect provider
                # Retry-After; no fallback to evade throttling.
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

def children(node,name):
    return [x for x in node if x.tag.rsplit("}",1)[-1]==name]
def one(node,name):
    xs=children(node,name);need(len(xs)==1,"VOTABLE_INVALID");return xs[0]
def xtype(field):
    typ=field.attrib.get("datatype")
    size=field.attrib.get("arraysize","1")
    if typ in ("char","unicodeChar"):
        need(re.fullmatch(r"(?:[1-9]\d*)?\*|[1-9]\d*",size),"TAP_DATATYPE")
    else:
        need(typ in ("boolean","unsignedByte","short","int","long","float","double")
             and size=="1","TAP_DATATYPE")
    return typ,size
def scalar_text(value,typ):
    if value=="" or value=="?" and typ=="boolean":return None
    if typ in ("char","unicodeChar"):return value
    if typ=="boolean":
        need(value in ("T","F","1","0","true","false","True","False"),"TAP_DATATYPE")
        return value in ("T","1","true","True")
    if typ in ("unsignedByte","short","int","long"):
        need(re.fullmatch(r"-?\d+",value),"TAP_DATATYPE")
        x=int(value);bounds={"unsignedByte":(0,255),"short":(-2**15,2**15-1),"int":(-2**31,2**31-1),"long":(-2**63,2**63-1)}
        need(bounds[typ][0]<=x<=bounds[typ][1],"TAP_DATATYPE");return x
    try:x=float(value)
    except ValueError:raise Gate("TAP_DATATYPE") from None
    return x if math.isfinite(x) else None

def binary2(raw,fields):
    # VOTable BINARY2: null bitmap followed by serialized values, including
    # bytes for null cells. Scalar numerics, scalar/fixed/variable strings only.
    specs=[xtype(f) for f in fields]
    off=0;n=len(fields);bitmap=(n+7)//8;rows=[]
    def read(k):
        nonlocal off
        need(k>=0 and off+k<=len(raw),"VOTABLE_INVALID")
        data=raw[off:off+k];off+=k;return data
    while off<len(raw):
        flags=read(bitmap);row=[]
        for i,(typ,size) in enumerate(specs):
            if typ in ("char","unicodeChar"):
                count=struct.unpack(">i",read(4))[0] if size.endswith("*") else int(size)
                if size.endswith("*") and size[:-1]:need(count<=int(size[:-1]),"VOTABLE_INVALID")
                unit=2 if typ=="unicodeChar" else 1
                cell=read(count*unit)
                if flags[i//8]&(128>>(i%8)):v=None
                else:
                    try:v=cell.decode("utf-16-be" if unit==2 else "ascii").rstrip("\x00")
                    except UnicodeError:raise Gate("VOTABLE_INVALID") from None
            elif typ=="boolean":
                byte=read(1)
                v=None if flags[i//8]&(128>>(i%8)) else scalar_text(byte.decode("ascii"),typ)
            else:
                fmt={"unsignedByte":">B","short":">h","int":">i","long":">q","float":">f","double":">d"}[typ]
                v=struct.unpack(fmt,read(struct.calcsize(fmt)))[0]
                if flags[i//8]&(128>>(i%8)) or isinstance(v,float) and not math.isfinite(v):v=None
            row.append(v)
        rows.append(row)
    need(off==len(raw),"VOTABLE_INVALID");return rows

def votable(data,names):
    need(b"\0" not in data and b"<!DOCTYPE" not in data.upper() and b"<!ENTITY" not in data.upper(),"XML_UNSAFE")
    try:root=ET.fromstring(data.decode("utf-8-sig"))
    except (ValueError,UnicodeError,ET.ParseError):raise Gate("VOTABLE_INVALID") from None
    need(root.tag.rsplit("}",1)[-1]=="VOTABLE","VOTABLE_INVALID")
    resources=[r for r in children(root,"RESOURCE") if r.get("type")=="results"]
    need(len(resources)==1,"VOTABLE_INVALID");res=resources[0]
    statuses=[x.get("value") for x in res.iter() if x.tag.rsplit("}",1)[-1]=="INFO" and x.get("name")=="QUERY_STATUS"]
    need(statuses and all(v=="OK" for v in statuses),"TAP_STATUS")
    table=one(res,"TABLE")
    before=[]
    for node in res:
        if node is table:break
        if node.tag.rsplit("}",1)[-1]=="INFO" and node.get("name")=="QUERY_STATUS":before.append(node.get("value"))
    need(before==["OK"],"TAP_STATUS")
    fields=children(table,"FIELD")
    got=[f.get("name","").lower() for f in fields]
    need(got==list(names) and len(got)==len(set(got)),"TAP_SCHEMA")
    specs=[xtype(f) for f in fields]
    d=one(table,"DATA")
    need(len(d)==1 and d[0].tag.rsplit("}",1)[-1] in ("TABLEDATA","BINARY2"),"VOTABLE_INVALID")
    if children(d,"TABLEDATA"):
        rows=[]
        td_table=one(d,"TABLEDATA")
        trs=children(td_table,"TR");need(len(trs)==len(td_table),"VOTABLE_INVALID")
        for tr in trs:
            tds=children(tr,"TD");need(len(tds)==len(tr)==len(fields),"VOTABLE_INVALID")
            row=[]
            for td,(typ,size),f in zip(tds,specs,fields):
                need(len(td)==0,"VOTABLE_INVALID")
                v=(td.text or "").strip()
                vals=children(f,"VALUES");need(len(vals)<=1,"VOTABLE_INVALID")
                sentinel=vals[0].get("null") if vals else None
                row.append(None if sentinel is not None and v==sentinel else scalar_text(v,typ))
            rows.append(row)
    else:
        stream=one(one(d,"BINARY2"),"STREAM")
        need(stream.get("encoding")=="base64" and stream.get("href") is None and len(stream)==0,"VOTABLE_INVALID")
        try:b=base64.b64decode(re.sub(r"\s+","",stream.text or ""),validate=True)
        except ValueError:raise Gate("VOTABLE_INVALID") from None
        need(len(b)<=LIMIT,"SIZE_LIMIT");rows=binary2(b,fields)
    nrows=table.get("nrows")
    need(nrows is None or nrows.isdecimal() and int(nrows)==len(rows),"VOTABLE_INVALID")
    return [dict(zip(got,r)) for r in rows],{name:f for name,f in zip(got,fields)}

def tap(query,names,maxrec,deadline,c):
    need(isinstance(maxrec,int) and maxrec>0,"LOCAL_FAIL")
    return votable(post(ESA,{"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","MAXREC":str(maxrec),"QUERY":query},
        ("application/x-votable+xml","text/xml","application/xml"),deadline,c),names)

# Exact ESA schema names and expected scalar metadata/type/units.
CORRS=("ra_dec_corr","ra_parallax_corr","ra_pmra_corr","ra_pmdec_corr","dec_parallax_corr","dec_pmra_corr",
       "dec_pmdec_corr","parallax_pmra_corr","parallax_pmdec_corr","pmra_pmdec_corr")
PARAMS=("ra","dec","parallax","pmra","pmdec")
SOURCE=("source_id","solution_id","designation","ref_epoch","ra","ra_error","dec","dec_error","parallax","parallax_error",
    "pmra","pmra_error","pmdec","pmdec_error",*CORRS,"astrometric_params_solved","radial_velocity",
    "radial_velocity_error","ruwe","duplicated_source","non_single_star","phot_g_mean_mag")
DR2=("source_id","ra","dec","ref_epoch","phot_g_mean_mag")
NEIGH=("dr2_source_id","dr3_source_id","angular_distance","magnitude_difference","proper_motion_propagation")
TABLES={"gaiadr2.gaia_source":DR2,"gaiadr3.dr2_neighbourhood":NEIGH,"gaiadr3.gaia_source":SOURCE}
PM={"mas/yr","mas/a","mas.yr**-1","mas.a**-1","mas yr-1","mas yr**-1","mas yr^-1","mas.yr-1"}
RV={"km/s","km.s**-1","km s-1","km s**-1","km s^-1","km.s-1"}
DIM={"","1"}
def expectation(name):
    if name in ("source_id","solution_id","dr2_source_id","dr3_source_id","candidate_count"):return {"LONG","BIGINT"},DIM
    if name=="designation":return {"CHAR","VARCHAR","UNICODECHAR"},DIM
    if name in ("proper_motion_propagation","duplicated_source"):return {"BOOLEAN"},DIM
    if name in ("astrometric_params_solved","non_single_star"):return {"UNSIGNEDBYTE","SHORT","INT","LONG","SMALLINT","INTEGER","BIGINT"},DIM
    if name in ("ra","dec"):return {"DOUBLE"},{"deg"}
    if name=="ref_epoch":return {"DOUBLE"},{"yr","a"}
    if name in ("pmra","pmdec"):return {"DOUBLE"},PM
    if name=="parallax":return {"DOUBLE"},{"mas"}
    if name in ("ra_error","dec_error","parallax_error","angular_distance"):return {"FLOAT","REAL","DOUBLE"},{"mas"}
    if name in ("pmra_error","pmdec_error"):return {"FLOAT","REAL","DOUBLE"},PM
    if name in ("radial_velocity","radial_velocity_error"):return {"FLOAT","REAL","DOUBLE"},RV
    if name in ("phot_g_mean_mag","magnitude_difference"):return {"FLOAT","REAL","DOUBLE"},{"mag"}
    if name in CORRS or name=="ruwe":return {"FLOAT","REAL","DOUBLE"},DIM
    raise Gate("LOCAL_FAIL")
def verify_decl(name,datatype,unit):
    ty,us=expectation(name)
    need(isinstance(datatype,str) and datatype.upper().split(":")[-1] in ty,"TAP_DATATYPE")
    need((unit or "") in us,"TAP_UNIT")
def metadata(rows):
    expected={(t,k) for t,ks in TABLES.items() for k in ks}
    seen=set()
    for r in rows:
        key=(r["table_name"].lower(),r["column_name"].lower())
        need(key in expected and key not in seen,"TAP_SCHEMA")
        verify_decl(key[1],r["datatype"],r["unit"]);seen.add(key)
    need(seen==expected,"TAP_SCHEMA")
def metadata_query():
    # Avoid Cartesian field-name superset across schemas: exact OR clauses.
    clauses=[]
    for t,ks in TABLES.items():
        clauses.append("(table_name='"+t+"' AND column_name IN ("+",".join("'"+k+"'" for k in ks)+"))")
    return "SELECT table_name,column_name,datatype,unit FROM TAP_SCHEMA.columns WHERE "+" OR ".join(clauses)
def verify_fields(fields,mapping):
    need(set(fields)==set(mapping),"TAP_SCHEMA")
    for out,original in mapping.items():verify_decl(original,fields[out].get("datatype"),fields[out].get("unit"))
def count_result(rows,fields,dr2):
    verify_fields(fields,{"dr2_source_id":"source_id","candidate_count":"candidate_count"})
    need(len(rows)<=1,"BRIDGE_INCOMPLETE")
    if not rows:raise Gate("DR2_MISSING")
    row=rows[0];need(exact_long(row["dr2_source_id"])==dr2 and isinstance(row["candidate_count"],int)
        and not isinstance(row["candidate_count"],bool) and row["candidate_count"]>=0,"BRIDGE_INCOMPLETE")
    return row["candidate_count"]
BRIDGE_NAMES=("dr2_source_id","dr3_source_id","angular_distance","magnitude_difference","proper_motion_propagation",
              "dr2_ra","dr2_dec","dr2_ref_epoch","dr2_phot_g_mean_mag")
def bridge_result(rows,fields,dr2,count):
    verify_fields(fields,{**{k:k for k in NEIGH},"dr2_ra":"ra","dr2_dec":"dec","dr2_ref_epoch":"ref_epoch","dr2_phot_g_mean_mag":"phot_g_mean_mag"})
    need(len(rows)==max(1,count),"BRIDGE_INCOMPLETE")
    ids=set();selected=[]
    for r in rows:
        need(exact_long(r["dr2_source_id"])==dr2 and finite(r["dr2_ra"]) and 0<=r["dr2_ra"]<360
             and finite(r["dr2_dec"]) and -90<=r["dr2_dec"]<=90 and r["dr2_ref_epoch"]==2015.5,"BRIDGE_INCOMPLETE")
        if count==0:
            need(all(r[k] is None for k in NEIGH[1:]),"BRIDGE_INCOMPLETE")
            continue
        x=exact_long(r["dr3_source_id"])
        need(x not in ids and finite(r["angular_distance"]) and r["angular_distance"]>=0
             and isinstance(r["proper_motion_propagation"],bool),"BRIDGE_INCOMPLETE")
        ids.add(x);selected.append(r)
    need(len(ids)==count,"BRIDGE_INCOMPLETE");return selected
def source_result(rows,fields,candidates):
    verify_fields(fields,{k:k for k in SOURCE})
    expected={exact_long(x["dr3_source_id"]) for x in candidates};actual={}
    for s in rows:
        k=exact_long(s["source_id"])
        need(k in expected and k not in actual and s["designation"]=="Gaia DR3 "+str(k)
             and exact_long(s["solution_id"])>0 and s["ref_epoch"]==2016.0 and finite(s["ra"]) and 0<=s["ra"]<360
             and finite(s["dec"]) and -90<=s["dec"]<=90,"SOURCE_INCOMPLETE")
        actual[k]=s
    need(set(actual)==expected,"SOURCE_INCOMPLETE");return actual

def covariance_valid(s):
    # Published formal 5D covariance only. RV covariance is not assumed.
    if s["astrometric_params_solved"] not in (31,95):return False
    if not all(finite(s[k]) for k in PARAMS):return False
    sig=[s[k+"_error"] for k in PARAMS]
    if not all(finite(v) and v>0 for v in sig):return False
    cov=[[0.0]*5 for _ in range(5)]
    for i in range(5):
        cov[i][i]=sig[i]**2
        for j in range(i+1,5):
            r=s[PARAMS[i]+"_"+PARAMS[j]+"_corr"]
            if not finite(r) or abs(r)>1:return False
            cov[i][j]=cov[j][i]=r*sig[i]*sig[j]
    l=[[0.0]*5 for _ in range(5)]
    for i in range(5):
        for j in range(i+1):
            t=cov[i][j]-math.fsum(l[i][k]*l[j][k] for k in range(j))
            if i==j:
                if not finite(t) or t<=0:return False
                l[i][j]=math.sqrt(t)
            else:
                l[i][j]=t/l[j][j]
                if not finite(l[i][j]):return False
    return True

def relation_delta_mas(r,s):
    # Independent evaluation of the documented ESA DR2-neighbourhood
    # linearized 0.5-year coordinate propagation; not a new identity threshold.
    a,d=s["ra"],s["dec"]
    if r["proper_motion_propagation"]:
        if not finite(s["pmra"]) or not finite(s["pmdec"]) or abs(d)>=90:return None
        dt=r["dr2_ref_epoch"]-s["ref_epoch"]
        a=(a+dt*s["pmra"]/3600000/math.cos(math.radians(d)))%360
        d+=dt*s["pmdec"]/3600000
    if not (-90<=d<=90):return None
    def unit(ra,dec):
        ra,dec=map(math.radians,(ra,dec))
        return math.cos(dec)*math.cos(ra),math.cos(dec)*math.sin(ra),math.sin(dec)
    u=unit(a,d);v=unit(r["dr2_ra"],r["dr2_dec"])
    cross=(u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0])
    theta=math.atan2(math.sqrt(math.fsum(z*z for z in cross)),math.fsum(x*y for x,y in zip(u,v)))
    return math.degrees(theta)*3600000-r["angular_distance"]

def counters():
    return {"scope":"FIXED_PUBLIC_FIXTURE_DR2_DR3_SOURCE_EVIDENCE","official_requests":0,"retry_after_header_present":False,"verified_response_receipts":[],
        "public_tic_identity_verified":False,"tic_duplicate_or_split_warning":None,"metadata_fields_verified":0,
        "bridge_complete":False,"candidate_count":None,"source_rows_verified":0,"formal_5d_covariance_valid":0,
        "rv_value_and_error_present":0,"linear_epoch_relation_diagnostics":0,"linear_epoch_max_abs_difference_mas":None,
        "full_6d_covariance_verified":False,"source_exclusivity_proven":False,"aperture_prf_membership_verified":False,
        "statistical_independence_proven":False,"fap":None,"fpp":None,"nfpp":None,"outcome":"LOCAL_FAIL"}
def conduct(c,deadline):
    req={"service":"Mast.Catalogs.Filtered.Tic","format":"json","pagesize":500,"page":1,
         "params":{"columns":"ID,version,GAIA,ra,dec,pmRA,pmDEC,contratio,disposition,Tmag",
                   "filters":[{"paramName":"ID","values":[TIC]}]}}
    dr2,warning=tic_reference(post(MAST,{"request":json.dumps(req,separators=(",",":"))},
        ("application/json","text/json"),deadline,c))
    c["public_tic_identity_verified"]=True;c["tic_duplicate_or_split_warning"]=warning
    nfields=sum(map(len,TABLES.values()))
    rows,fields=tap(metadata_query(),("table_name","column_name","datatype","unit"),nfields,deadline,c)
    need(all(fields[k].get("datatype") in ("char","unicodeChar") for k in fields),"TAP_DATATYPE")
    metadata(rows);c["metadata_fields_verified"]=nfields
    base=" FROM gaiadr2.gaia_source AS d LEFT OUTER JOIN gaiadr3.dr2_neighbourhood AS n ON n.dr2_source_id=d.source_id WHERE d.source_id="+str(dr2)
    rows,fields=tap("SELECT d.source_id AS dr2_source_id,COUNT(n.dr3_source_id) AS candidate_count"+base+" GROUP BY d.source_id",
        ("dr2_source_id","candidate_count"),1,deadline,c)
    n=count_result(rows,fields,dr2)
    rows,fields=tap("SELECT d.source_id AS dr2_source_id,n.dr3_source_id,n.angular_distance,n.magnitude_difference,n.proper_motion_propagation,"
        "d.ra AS dr2_ra,d.dec AS dr2_dec,d.ref_epoch AS dr2_ref_epoch,d.phot_g_mean_mag AS dr2_phot_g_mean_mag"+base,
        BRIDGE_NAMES,max(1,n),deadline,c)
    bridge=bridge_result(rows,fields,dr2,n);c["bridge_complete"]=True;c["candidate_count"]=n
    if not bridge:raise Gate("NO_CATALOGUE_LINK")
    ids=sorted(exact_long(r["dr3_source_id"]) for r in bridge)
    rows,fields=tap("SELECT "+",".join(SOURCE)+" FROM gaiadr3.gaia_source WHERE source_id IN ("+",".join(map(str,ids))+")",
        SOURCE,len(ids),deadline,c)
    sources=source_result(rows,fields,bridge);c["source_rows_verified"]=len(sources)
    diffs=[]
    for r in bridge:
        s=sources[exact_long(r["dr3_source_id"])]
        c["formal_5d_covariance_valid"]+=int(covariance_valid(s))
        c["rv_value_and_error_present"]+=int(finite(s["radial_velocity"]) and finite(s["radial_velocity_error"]) and s["radial_velocity_error"]>0)
        d=relation_delta_mas(r,s)
        if d is not None and math.isfinite(d):diffs.append(abs(d))
    c["linear_epoch_relation_diagnostics"]=len(diffs)
    c["linear_epoch_max_abs_difference_mas"]=max(diffs) if diffs else None
    c["outcome"]="CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE" if c["formal_5d_covariance_valid"]==n else "CANDIDATE_ROWS_COMPLETE_COVARIANCE_UNRESOLVED"

BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
FIXTURE_MANIFEST=ROOT/"research/calibration-lc-aperture-v1/manifest.json"

def sha_file(p):
    need(p.is_file() and not p.is_symlink(),"LOCAL_FAIL")
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def git(*args):
    x=subprocess.run(["git",*args],cwd=ROOT,capture_output=True,timeout=10)
    need(x.returncode==0,"LOCAL_FAIL")
    return x.stdout
def fixture_proof():
    rows=json.loads(FIXTURE_MANIFEST.read_text())
    need(len(rows)==2 and {(x["tic"],x["sector"]) for x in rows}=={(TIC,1),(TIC,3)},"LOCAL_FAIL")
    for x in rows:
        path=ROOT/x["path"]
        need(path.stat().st_size==x["bytes"] and sha_file(path)==x["sha256"]
             and git("rev-parse","HEAD:"+x["path"]).decode().strip()==x["blob"],"LOCAL_FAIL")
    return 2
def live_guard():
    need(os.environ.get("GITHUB_REF")=="refs/heads/research-calibration-prospective"
         and os.environ.get("GITHUB_REPOSITORY")=="Xilonalpha/farafals"
         and os.environ.get("GITHUB_RUN_ATTEMPT")=="1" and os.environ.get("GITHUB_EVENT_NAME")=="push","LOCAL_FAIL")
    marker=BASE/"LIVE-ONCE.json"
    need(marker.is_file() and not marker.is_symlink(),"LOCAL_FAIL")
    z=json.loads(marker.read_text())
    need(set(z)=={"synthetic_sha","synthetic_run_id","synthetic_workflow_id","manifest_sha256"},"LOCAL_FAIL")
    p=z["synthetic_sha"];h=os.environ["GITHUB_SHA"]
    need(re.fullmatch(r"[a-f0-9]{40}",p) and re.fullmatch(r"[a-f0-9]{40}",h) and p!=h
         and type(z["synthetic_run_id"]) is int and z["synthetic_run_id"]>0
         and type(z["synthetic_workflow_id"]) is int and z["synthetic_workflow_id"]>0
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
    parser=argparse.ArgumentParser()
    parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c=counters();c["exact_public_fits_identity_pre_post_verified"]=False
    try:
        live_guard()
        fixture_proof()
        try:conduct(c,time.monotonic()+240)
        finally:
            fixture_proof();c["exact_public_fits_identity_pre_post_verified"]=True
    except Gate as e:c["outcome"]=e.code
    except Exception:c["outcome"]="LOCAL_FAIL"
    # No raw response, IDs (even the public derived Gaia ID), query, local path,
    # credentials or exception detail. Public fixed fixture identity is code-pinned.
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"] in ("CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE","CANDIDATE_ROWS_COMPLETE_COVARIANCE_UNRESOLVED") else 1
if __name__=="__main__":raise SystemExit(main())
