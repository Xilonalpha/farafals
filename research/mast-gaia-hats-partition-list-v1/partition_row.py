"""One documented public Gaia example: index, exact S3 partition listing, bounded leaves."""
import hashlib,http.client,json,math,pathlib,re,ssl,sys,time,urllib.parse,xml.etree.ElementTree as ET
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"mast-gaia-hats-public-row-v1"))
import public_row as q
import pyarrow as pa
h=q.h;need=q.need
NS="{http://s3.amazonaws.com/doc/2006-03-01/}"
PAGE_CAP=1024*1024
def ident_text(s):
    need(type(s) is str and bool(re.fullmatch(r'"[0-9a-fA-F]{32}(?:-[1-9][0-9]*)?"',s)),"LIST_ETAG")
    return s
def integer(s,limit):
    need(type(s) is str and bool(re.fullmatch(r"[0-9]{1,19}",s)) and int(s)<=limit,"LIST_INTEGER")
    return int(s)
def value(node,name,required=True):
    xs=node.findall(NS+name);need(len(xs)==1 or (not required and not xs),"LIST_FIELD")
    if not xs:return None
    need(not len(xs[0]) and xs[0].text is not None,"LIST_FIELD")
    return xs[0].text
def decoded(s):
    need(not re.search(r"%(?![0-9a-fA-F]{2})",s),"LIST_ENCODING")
    return urllib.parse.unquote(s,encoding="utf-8",errors="strict")
def parse_page(raw,prefix,token):
    need(0<len(raw)<=PAGE_CAP and b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"LIST_XML")
    try:root=ET.fromstring(raw)
    except ET.ParseError:raise h.Fail("LIST_XML")
    need(root.tag==NS+"ListBucketResult","LIST_XML_ROOT")
    allowed={"Name","Prefix","MaxKeys","EncodingType","KeyCount","IsTruncated","ContinuationToken","NextContinuationToken","Contents"}
    need(all(x.tag in {NS+k for k in allowed} for x in root),"LIST_UNEXPECTED_FIELD")
    need(value(root,"Name")=="stpubdata" and value(root,"EncodingType")=="url" and decoded(value(root,"Prefix"))==prefix,"LIST_SCOPE")
    need(integer(value(root,"MaxKeys"),1000)==1000,"LIST_MAX_KEYS")
    need(value(root,"ContinuationToken",False)==token,"LIST_TOKEN_ECHO")
    items=root.findall(NS+"Contents")
    need(integer(value(root,"KeyCount"),1000)==len(items),"LIST_KEY_COUNT")
    truncated=value(root,"IsTruncated");need(truncated in ("true","false"),"LIST_TRUNCATED")
    nxt=value(root,"NextContinuationToken",False)
    need((truncated=="true")==bool(nxt) and (not nxt or (len(nxt)<=4096 and len(items)>0)),"LIST_NEXT_TOKEN")
    result=[]
    for item in items:
        need(all(c.tag in {NS+k for k in ("Key","LastModified","ETag","Size","StorageClass","ChecksumAlgorithm","ChecksumType")} for c in item),"LIST_ITEM_FIELD")
        key=decoded(value(item,"Key"))
        need(key.startswith(prefix),"LIST_BOUNDARY")
        # A file-prefix may also match suffix objects: reject rather than infer unrelated types.
        need(key.startswith(q.MAIN.lstrip("/")),"LIST_MAIN_PATH")
        rel=q.safe_path(key[len(q.MAIN.lstrip("/")):])
        need((key==prefix) if prefix.endswith(".parquet") else key!=prefix,"LIST_BOUNDARY")
        size=integer(value(item,"Size"),2**63-1);need(size>=12,"LIST_OBJECT_SIZE")
        result.append((rel,(size,ident_text(value(item,"ETag")))))
    need(all(a[0]<b[0] for a,b in zip(result,result[1:])),"LIST_ORDER_OR_DUPLICATE")
    return result,nxt

class ListedTransport(q.Transport):
    def __init__(self):
        super().__init__();self.allowed=set();self.listed={};self.decompressed=0
    def get(self,path,start,stop=None,identity=None):
        if path.startswith(q.MAIN):
            need(path in self.listed,"UNLISTED_MAIN_OBJECT")
            expected=self.listed[path]
            need(identity is None or identity==expected,"LIST_REVISION_MISMATCH")
            identity=expected
        return super().get(path,start,stop,identity)
    def list_page(self,prefix,token):
        need(prefix in self.allowed,"UNAPPROVED_LIST_PREFIX")
        budget=min(PAGE_CAP,q.CAP-self.used)
        need(budget>0 and self.requests<256,"LIST_BUDGET")
        remaining=self.end-time.monotonic();need(remaining>0,"TIME_BUDGET")
        params={"list-type":"2","prefix":prefix,"max-keys":"1000","encoding-type":"url"}
        if token is not None:params["continuation-token"]=token
        target="/?"+urllib.parse.urlencode(params)
        self.requests+=1;self.used+=budget
        c=http.client.HTTPSConnection(h.HOST,443,timeout=min(20,remaining),context=ssl.create_default_context())
        try:
            c.request("GET",target,headers={"Accept-Encoding":"identity","User-Agent":"SINTESYS-static-public-example/1"})
            r=c.getresponse();need(r.status==200,"LIST_"+("RATE_LIMIT" if r.status==429 else "HTTP_STATUS"))
            hs={}
            for k,v in r.getheaders():
                k=k.lower()
                if k in ("content-length","content-encoding","transfer-encoding"):
                    need(k not in hs,"LIST_DUP_HEADER");hs[k]=v
            need(hs.get("content-encoding","identity")=="identity","LIST_ENCODING")
            if "content-length" in hs:
                need("transfer-encoding" not in hs,"LIST_FRAMING")
                n=integer(hs["content-length"],budget);need(n>0,"LIST_LENGTH")
                raw=r.read(n);need(len(raw)==n,"LIST_TRUNCATED_BODY")
            else:
                need(hs.get("transfer-encoding","").lower()=="chunked","LIST_FRAMING")
                raw=r.read(budget);need(0<len(raw)<budget,"LIST_BODY_BUDGET")
            self.used-=budget-len(raw)
            self.receipts.append({"list_prefix_sha256":h.sha(prefix.encode()),"list_response_sha256":h.sha(raw),"bytes":len(raw)})
            return parse_page(raw,prefix,token)
        finally:c.close()
    def reserve_decompression(self,md,names):
        total=0
        for i in range(md.num_row_groups):
            g=md.row_group(i)
            if q.candidate(g):
                for name in names:
                    n=q.col(g,name).total_uncompressed_size;need(n>0,"CHUNK_EXTENT");total+=n
        need(total<=q.MEM-self.decompressed,"AGGREGATE_DECOMPRESSED_BUDGET")
        self.decompressed+=total

def list_partition(t,order,pixel):
    base=q.MAIN.lstrip("/")+f"Norder={order}/Dir={(pixel//10000)*10000}/Npix={pixel}"
    prefixes=(base+".parquet",base+"/");t.allowed=set(prefixes)
    modes=[]
    for prefix in prefixes:
        files={};token=None;seen=set();last=None
        while True:
            items,nxt=t.list_page(prefix,token)
            for path,ident in items:
                need(q.leaf_matches(path,order,pixel) and path not in files and (last is None or last<path),"LIST_DUPLICATE_OR_BOUNDARY")
                files[path]=ident;last=path
            if nxt is None:break
            need(nxt not in seen and nxt!=token,"LIST_PAGINATION_LOOP")
            seen.add(nxt);token=nxt
        modes.append(files)
    need(bool(modes[0])!=bool(modes[1]),"LIST_LAYOUT_AMBIGUOUS_OR_EMPTY")
    files=modes[0] or modes[1]
    need(len(files)==1 if modes[0] else bool(files),"LIST_FILE_LAYOUT")
    t.listed={q.MAIN+path:ident for path,ident in files.items()}
    return files

def index_lookup(t):
    md,sc,_,_=q.footer(t,q.INDEX+"_metadata",True)
    groups=q.summary_paths(md,sc)
    names=("source_id","Norder","Npix")
    need(all(pa.types.is_integer(sc.field(n).type) for n in names[1:]),"INDEX_FIELDS")
    rows=[]
    for path,gs in sorted(groups.items()):
        if not any(q.candidate(g) for g in gs):continue
        raw=q.footer(t,q.INDEX+path)
        need(raw[1].field("source_id").type==pa.int64() and all(pa.types.is_integer(raw[1].field(n).type) for n in names[1:]),"INDEX_FIELDS")
        t.reserve_decompression(raw[0],names)
        rows.extend(q.projected(t,q.INDEX+path,raw[0],raw[1],gs,names,raw[2],raw[3]))
        need(len(rows)<=1,"DUPLICATE_INDEX_SOURCE")
    need(len(rows)==1,"INDEX_SOURCE_NOT_FOUND")
    r=rows[0];order,pixel=r["Norder"],r["Npix"]
    need(r["source_id"]==q.ID and type(order) is int and type(pixel) is int and 0<=order<=29 and 0<=pixel<12*4**order,"INDEX_PIXEL")
    return order,pixel

def conduct(t,emit=lambda data:print(json.dumps(data,sort_keys=True),flush=True)):
    order,pixel=index_lookup(t)
    # Durable public-example mapping receipt precedes ALL listing/leaf operations.
    mapping={"stage":"INDEX_MAPPING_VERIFIED","public_example_source_id":q.ID,"Norder":order,"Npix":pixel,
             "requests":t.requests,"bytes_reserved":t.used,"receipts":list(t.receipts)}
    emit(mapping)
    files=list_partition(t,order,pixel)
    emit({"stage":"PARTITION_LIST_COMPLETE","listed_objects":len(files),"public_example_source_id":q.ID,
          "listing_scope":"S3 reported exhaustive prefix pages; not a transactional multi-object snapshot",
          "objects":[{"relative_path":path,"path_sha256":h.sha(path.encode()),"size":ident[0],"etag":ident[1],"etag_sha256":h.sha(ident[1].encode())} for path,ident in sorted(files.items())],
          "receipts":list(t.receipts)})
    leaves=[];count=0
    # Inspect ALL listed physical leaves before decoding source values.
    for path,ident in sorted(files.items()):
        raw=q.footer(t,q.MAIN+path)
        need(raw[2]==ident,"LIST_REVISION_MISMATCH")
        md,sc=raw[:2];q.source_schema(sc)
        need(sc.field("source_id").type==pa.int64() and md.num_row_groups>0,"LEAF_SCHEMA")
        # Leaf file must be self-contained. No external parquet column references.
        for i in range(md.num_row_groups):
            g=md.row_group(i)
            need(all(not g.column(j).file_path for j in range(g.num_columns)),"EXTERNAL_LEAF_CHUNK")
            count+=int(q.candidate(g))
        t.reserve_decompression(md,h.FIELDS)
        leaves.append((path,raw))
    need(count>0,"SOURCE_MINMAX_NOT_FOUND")
    rows=[]
    for path,raw in leaves:
        md,sc,ident,chunks=raw
        # The listing is the completeness source; there is NO main global summary comparison.
        # Passing the actual groups merely reuses q.projected's unchanged validated byte planner.
        groups=[md.row_group(i) for i in range(md.num_row_groups)]
        if any(q.candidate(g) for g in groups):
            rows.extend(q.projected(t,q.MAIN+path,md,sc,groups,h.FIELDS,ident,chunks))
            need(len(rows)<=1,"DUPLICATE_SOURCE")
    need(len(rows)==1,"SOURCE_NOT_FOUND")
    r=rows[0];result=q.check_row(r)
    result.update(public_example_rows=1,selected_row_sha256=h.sha(json.dumps(r,sort_keys=True,allow_nan=False).encode()),
        source_query_permitted=False,main_global_metadata_requested=False,listed_leaf_objects=len(files),candidate_rowgroups=count,
        decompressed_bytes_reserved=t.decompressed)
    return result

def main():
    t=ListedTransport()
    try:
        result=conduct(t);result.update(outcome="PUBLIC_EXAMPLE_VERIFIED",requests=t.requests,bytes_reserved=t.used,receipts=t.receipts)
        print(json.dumps(result,sort_keys=True))
    except h.Fail as e:
        print(json.dumps({"outcome":str(e),"requests":t.requests,"bytes_reserved":t.used,"receipts":t.receipts,"source_query_permitted":False},sort_keys=True));raise SystemExit(1)
    except Exception:
        print(json.dumps({"outcome":"TRANSPORT_OR_RUNTIME_FAILURE","requests":t.requests,"bytes_reserved":t.used,"receipts":t.receipts,"source_query_permitted":False},sort_keys=True));raise SystemExit(1)
if __name__=="__main__":main()
