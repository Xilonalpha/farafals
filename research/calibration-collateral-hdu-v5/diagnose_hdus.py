"""V5 metadata-only diagnosis of two documented native TESS collateral HDUs."""
import argparse
import dataclasses
import decimal
import hashlib
import http.client
import json
from pathlib import Path
import re
import signal
import ssl
import sys

HERE=Path(__file__).resolve().parent
OLD=HERE.parent/"calibration-collateral-v4b-r2"
OLD_SHA="14f29f650e44a65d2f53e20b0d654908308ebf97e26e87eb57ad5ebdb2b55695"
if hashlib.sha256((OLD/"stage1_metadata.py").read_bytes()).hexdigest()!=OLD_SHA:
    raise SystemExit("V5_REJECTED_OLD_SOURCE")
sys.path.insert(0,str(OLD))
import stage1_metadata as r2

req=r2.req
MAX_PER_OBJECT=8
MAX_BYTES=28_800
BLOCK=2880
SCOPE="STANDARD_COLLATERAL_TWO_HDU_METADATA_ONLY_NOT_H0"

def padded(n):
    return ((n+BLOCK-1)//BLOCK)*BLOCK

def extent(h,o,start,total,nfields):
    req(o[:8]==["XTENSION","BITPIX","NAXIS","NAXIS1","NAXIS2","PCOUNT","GCOUNT","TFIELDS"],"V5_BINTABLE_ORDER")
    req(h.get("XTENSION")=="BINTABLE" and type(h.get("BITPIX")) is int and h["BITPIX"]==8 and type(h.get("NAXIS")) is int and h["NAXIS"]==2,"V5_BINTABLE")
    req(h.get("ZTABLE") in (None,False) and h.get("ZIMAGE") in (None,False),"V5_COMPRESSED")
    keys=("NAXIS1","NAXIS2","PCOUNT","GCOUNT","TFIELDS")
    req(all(type(h.get(k)) is int for k in keys),"V5_TABLE_INTEGER")
    w,n,p,g,nf=(h[k] for k in keys)
    req(0<w<=total and 0<=n<=total and p==0 and g==1 and nf==nfields and start%BLOCK==0 and total%BLOCK==0 and 0<start<=total,"V5_TABLE_DIMENSIONS")
    req(h.get("THEAP",w*n)==w*n and type(h.get("THEAP",w*n)) is int,"V5_HEAP")
    req(n==0 or w<=(total-start)//n,"V5_TABLE_OVERFLOW")
    end=start+w*n
    req(start<=end<=total and padded(end)<=total,"V5_TABLE_TRUNCATED")
    req(not any(re.fullmatch(r"NAXIS\d+",k) and k not in ("NAXIS1","NAXIS2") for k in h),"V5_AXIS_EXTRA")
    return w,n,end,padded(end)

def fields(h,names,codes,width,arrays):
    n=len(names);ob=0;dims=[]
    for k in h:
        m=re.fullmatch(r"(TTYPE|TFORM|TUNIT|TDIM|TSCAL|TZERO|TNULL)(\d+)",k)
        if m:req(1<=int(m[2])<=n,"V5_COLUMN_INDEX")
    for j,(name,code) in enumerate(zip(names,codes),1):
        req(h.get(f"TTYPE{j}")==name,"V5_COLUMN_IDENTITY")
        form=h.get(f"TFORM{j}");m=re.fullmatch(r"(\d*)([JIED])",form) if isinstance(form,str) else None
        req(m is not None and m[2]==code,"V5_COLUMN_FORM")
        repeat=int(m[1] or "1")
        req(0<repeat<=width and (j in arrays or repeat==1),"V5_COLUMN_REPEAT")
        ob+=repeat*{"I":2,"J":4,"E":4,"D":8}[code];req(ob<=width,"V5_COLUMN_WIDTH")
        dim=r2.dimensions(h.get(f"TDIM{j}"),repeat)
        req(j not in arrays or f"TDIM{j}" in h,"V5_ARRAY_DIM");dims.append(dim)
        # Header scaling/null definitions checked before any future interpretation.
        sc=r2.dec(h.get(f"TSCAL{j}",1));r2.dec(h.get(f"TZERO{j}",0));req(sc!=0,"V5_SCALE_ZERO")
        null=h.get(f"TNULL{j}")
        req(null is None or (type(null) is int and code in ("I","J") and -2**({"I":15,"J":31}[code])<=null<2**({"I":15,"J":31}[code])),"V5_TNULL")
    req(ob==width,"V5_ROW_WIDTH")
    return dims

def first_extent(s,h,o,start):
    req(start>=8640,"V5_INITIAL_RANGE_OVERLAPS_TABLE")
    req(h.get("EXTNAME")==s.kind.upper()+"_3_4_A" and h.get("SIMDATA") is False and h.get("SECTOR")==5 and h.get("CAMERA")==3 and h.get("CCD")==4 and h.get("CCD_OUT")=="A","V5_COLLATERAL_IDENTITY")
    req(all(type(h[k]) is int for k in ("SECTOR","CAMERA","CCD")),"V5_COLLATERAL_IDENTITY_TYPE")
    w,n,end,after=extent(h,o,start,s.total,5)
    req(n>=32 and after<s.total,"V5_MISSING_COSMIC_HDU")
    dims=fields(h,["TIME","CADENCENO",s.kind.upper()+"_RAW",s.kind.upper()+"_CAL",s.kind.upper()+"_ERR"],["D","J","J","E","E"],w,{3,4,5})
    req(dims[2]==dims[3]==dims[4],"V5_ARRAY_SHAPE")
    return w,n,end,after

def cosmic_extent(s,h,o,start):
    req(h.get("EXTNAME")=="COSMIC_RAY" and h.get("SIMDATA") is False and h.get("INHERIT") is True and type(h.get("EXTVER")) is int and h["EXTVER"]==1,"V5_COSMIC_IDENTITY")
    for k,v in (("SECTOR",5),("CAMERA",3),("CCD",4),("CCD_OUT","A")):
        req(k not in h or (h[k]==v and type(h[k]) is type(v)),"V5_COSMIC_SCOPE_CONFLICT")
    w,n,end,after=extent(h,o,start,s.total,4)
    req(w==12,"V5_COSMIC_WIDTH")
    fields(h,["CADENCENO","RAWX","RAWY","COSMIC_RAY"],["J","I","I","E"],w,set())
    req(after==s.total,"V5_EXTRA_OR_TRUNCATED_HDU")
    return w,n,end,after

class MetadataBudget:
    def __init__(self,s,fetch):self.s=s;self.fetch=fetch;self.receipts=[];self.bytes=0
    def read(self,a,b):
        req(0<=a<=b<self.s.total and a%BLOCK==0 and (b+1)%BLOCK==0,"V5_REQUEST_BOUNDS")
        n=b-a+1;req(n==BLOCK or (a==0 and n==8640),"V5_REQUEST_SIZE")
        req(len(self.receipts)<MAX_PER_OBJECT and self.bytes+n<=MAX_BYTES,"V5_REQUEST_CAP")
        req(all(b<x["start"] or a>x["end"] for x in self.receipts),"V5_REQUEST_OVERLAP")
        self.bytes+=n
        t=self.fetch(self.s,a,b)
        req(r2.validate_http(self.s,a,b,t.status,t.headers)==n and type(t.body) is bytes and len(t.body)==n,"V5_HTTP_BODY")
        digest=r2.sha(t.body)
        self.receipts.append({"start":a,"end":b,"sha256":digest})
        return t.body

def scan(s,fetch):
    budget=MetadataBudget(s,fetch)
    initial=budget.read(0,8639)
    req(r2.sha(initial)==s.first_sha,"V5_INITIAL_PRIMARY_SHA")
    buf=initial
    for j in range(4):
        try:
            ph,po,pe=r2.header(buf,0)
            r2.require_primary(s,ph,po)
            req("NEXTEND" not in ph or (type(ph["NEXTEND"]) is int and ph["NEXTEND"]==2),"V5_PRIMARY_NEXTEND")
            h,o,start=r2.header(buf,pe)
            first=first_extent(s,h,o,start)
            break
        except r2.NeedHeader:
            req(j<3,"V5_FIRST_HEADER_BUDGET")
            buf+=budget.read(len(buf),len(buf)+BLOCK-1)
    # First table end verified structurally, and next header located by its fixed-length extent.
    # This never searches through or decodes table data.
    after=first[3]
    req(after>=start and after>=len(buf) and after+BLOCK<=s.total,"V5_NEXT_HEADER_OFFSET")
    # Earlier R2 layout guards, exercised within this *declared HDU* only.
    # The original physical object identity and exact EOF are independently checked above/below.
    try:
        v=r2.layout(dataclasses.replace(s,total=after),h,o,start)
        row_readiness="R2_DECLARED_FIRST_HDU_LAYOUT_READY_NOT_AUTHORIZED"
    except r2.Rejected as e:
        row_readiness="R2_FIRST_HDU_NOT_READY:"+str(e)
        v=None
    buf2=b""
    for j in range(4):
        a=after+len(buf2);buf2+=budget.read(a,a+BLOCK-1)
        try:
            ch,co,ce_rel=r2.header(buf2,0)
            ce=after+ce_rel
            second=cosmic_extent(s,ch,co,ce)
            break
        except r2.NeedHeader:req(j<3,"V5_COSMIC_HEADER_BUDGET")
    req(after+len(buf2)==ce,"V5_COSMIC_HEADER_OVERREAD")
    return {"kind":s.kind,"collateral":{"data_start":start,"row_width":first[0],"rows":first[1],"data_end":first[2],"next_header":after},"cosmic":{"header_start":after,"data_start":ce,"row_width":second[0],"rows":second[1],"data_end":second[2],"padded_object_end":second[3]},"object_bytes":s.total,"row_readiness":row_readiness,"metadata_bytes":budget.bytes,"metadata_ranges":budget.receipts}

def live_fetch(s,a,b):
    req(s in r2.FROZEN,"V5_LIVE_SOURCE")
    req(0<=a<=b<s.total and a%BLOCK==0 and (b-a+1==BLOCK or a==0 and b==8639),"V5_LIVE_RANGE")
    req(hasattr(signal,"setitimer"),"V5_LIVE_DEADLINE_UNAVAILABLE")
    def timeout(*_):raise TimeoutError()
    old=signal.signal(signal.SIGALRM,timeout);signal.setitimer(signal.ITIMER_REAL,20)
    conn=None
    try:
        conn=http.client.HTTPSConnection("archive.stsci.edu",timeout=12,context=ssl.create_default_context())
        conn.request("GET",s.path,headers={"Range":f"bytes={a}-{b}","If-Range":s.etag,"Accept-Encoding":"identity","Connection":"close","User-Agent":"SINTESYS-research-HDU-V5"})
        r=conn.getresponse();h=tuple(r.getheaders());n=r2.validate_http(s,a,b,r.status,h)
        buf=bytearray()
        while len(buf)<n:
            part=r.read(min(4096,n-len(buf)));req(bool(part),"V5_HTTP_BODY_SHORT");buf.extend(part)
        req(len(buf)==n,"V5_HTTP_BODY_LENGTH")
        return r2.Response(r.status,h,bytes(buf))
    except r2.Rejected:raise
    except (TimeoutError,OSError,http.client.HTTPException,ValueError):raise r2.Rejected("V5_HTTP_TRANSPORT_FAILURE") from None
    finally:
        if conn:conn.close()
        signal.setitimer(signal.ITIMER_REAL,0);signal.signal(signal.SIGALRM,old)

def main():
    ap=argparse.ArgumentParser();ap.add_argument("--metadata-only-live",action="store_true");args=ap.parse_args()
    if not args.metadata_only_live:raise SystemExit("REFUSED: V5 metadata-only requires explicit independently approved invocation; no data-row mode exists.")
    report={"scope":SCOPE,"targeted_row_range_requests":0,"stage2_authorized":False,"scientific_H0":False,"full_data_integrity_verified":False}
    try:
        r2.check_previous_receipts()
        report["objects"]=[]
        report["attempted_metadata_ranges"]=[]
        def record_fetch(s,a,b):
            report["attempted_metadata_ranges"].append({"kind":s.kind,"start":a,"end":b,"requested_bytes":b-a+1})
            return live_fetch(s,a,b)
        for s in r2.FROZEN:
            report["objects"].append(scan(s,record_fetch))
        req(sum(x["metadata_bytes"] for x in report["objects"])<=2*MAX_BYTES,"V5_TOTAL_CAP")
        report["status"]="DOCUMENTED_TWO_EXTENSION_METADATA_VERIFIED_NOT_SCIENTIFIC"
        print(json.dumps(report,indent=2,allow_nan=False))
    except r2.Rejected as e:
        report.update(status="NO_GO",reason=str(e));print(json.dumps(report));raise SystemExit(2)
    except (decimal.DecimalException,OverflowError,UnicodeError,TypeError,KeyError):
        report.update(status="NO_GO",reason="V5_MALFORMED_LAYOUT");print(json.dumps(report));raise SystemExit(2)
if __name__=="__main__":main()
