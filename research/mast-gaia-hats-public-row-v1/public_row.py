"""One documented public Gaia example, bounded static Parquet only."""
import hashlib,http.client,io,json,math,os,pathlib,re,ssl,struct,sys,time
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"mast-gaia-hats-schema-v1"))
import hats_schema as h
import numpy as np
import pyarrow as pa
import pyarrow.compute as pc
import pyarrow.parquet as pq

ID=6350084614282952448
ROOT="/gaia/gaia_dr3/public/hats/"
INDEX=ROOT+"gaia_source_id_index/dataset/"
MAIN=ROOT+"gaia/dataset/"
CAP=50*1024*1024
MEM=128*1024*1024
def need(x,reason):h.need(x,reason)
def safe_path(x):
    need(type(x) is str and len(x)<=256 and x.endswith(".parquet") and
        all(re.fullmatch(r"[A-Za-z0-9_=.-]+",v) and v not in (".","..") for v in x.split("/")),"LEAF_PATH")
    return x

class Transport:
    def __init__(self):
        self.used=0;self.requests=0;self.end=time.monotonic()+90;self.receipts=[]
    def get(self,path,start,stop=None,identity=None):
        need(path.startswith((INDEX,MAIN)) and (path.endswith("/_metadata") or safe_path(path[len(INDEX if path.startswith(INDEX) else MAIN):])),"OBJECT_PATH")
        n=8 if start==-8 and stop is None else stop-start+1
        need(n>0 and n<=CAP-self.used and self.requests<256,"TRANSFER_BUDGET")
        remaining=self.end-time.monotonic();need(remaining>0,"TIME_BUDGET")
        range_value="bytes=-8" if stop is None else f"bytes={start}-{stop}"
        headers={"Range":range_value,"Accept-Encoding":"identity","User-Agent":"SINTESYS-static-public-example/1"}
        if identity is not None:headers["If-Match"]=identity[1]
        self.used+=n;self.requests+=1
        c=http.client.HTTPSConnection(h.HOST,443,timeout=min(20,remaining),context=ssl.create_default_context())
        try:
            c.request("GET",path,headers=headers)
            r=c.getresponse();need(r.status==206,"HTTP_"+("RATE_LIMIT" if r.status==429 else "RANGE_STATUS"))
            hs={}
            for k,v in r.getheaders():
                k=k.lower()
                if k in ("content-range","content-length","etag","content-encoding","transfer-encoding"):
                    need(k not in hs,"DUP_HEADER");hs[k]=v
            need(hs.get("content-encoding","identity")=="identity" and "transfer-encoding" not in hs,"ENCODING")
            a=re.fullmatch(r"bytes ([0-9]{1,19})-([0-9]{1,19})/([0-9]{1,19})",hs.get("content-range",""))
            need(a is not None,"CONTENT_RANGE")
            lo,hi,total=map(int,a.groups())
            need(0<=lo<=hi<total and hi-lo+1==n and hs.get("content-length")==str(n),"RANGE_LENGTH")
            et=hs.get("etag","");need(bool(re.fullmatch(r'"[0-9a-fA-F]{32}(?:-[1-9][0-9]*)?"',et)),"ETAG")
            need((lo==total-8 and hi==total-1) if stop is None else (lo==start and hi==stop),"RANGE_OFFSET")
            need(identity is None or identity==(total,et),"REVISION_CHANGED")
            raw=r.read(n);need(len(raw)==n,"TRUNCATED")
            self.receipts.append({"object_sha256":h.sha(path.encode()),"etag_sha256":h.sha(et.encode()),"range":[lo,hi,total],"bytes_sha256":h.sha(raw)})
            return raw,(total,et)
        finally:c.close()

def footer(t,path,summary=False):
    tail,ident=t.get(path,-8)
    total=ident[0];need(total>=12 and tail[-4:]==b"PAR1","FOOTER_MAGIC")
    size=struct.unpack("<I",tail[:4])[0];off=total-8-size
    need(size>0 and off>=4 and (not summary or off==4),"FOOTER_EXTENT")
    need(size+4<=CAP-t.used,"FOOTER_BUDGET")
    head,_=t.get(path,0,3,ident);need(head==b"PAR1","HEADER_MAGIC")
    raw,_=t.get(path,off,total-9,ident)
    # Native Arrow reads exact original footer via a metadata-only buffer; no source rows.
    p=pq.ParquetFile(pa.BufferReader(head+raw+tail),pre_buffer=False,buffer_size=0,
        thrift_string_size_limit=CAP,thrift_container_size_limit=1000000,arrow_extensions_enabled=False)
    return p.metadata,p.schema_arrow,ident,[(0,head),(off,raw+tail)]

def col(g,name):
    xs=[g.column(i) for i in range(g.num_columns) if g.column(i).path_in_schema==name]
    need(len(xs)==1,"COLUMN_IDENTITY");return xs[0]
def candidate(g):
    c=col(g,"source_id");s=c.statistics
    need(c.physical_type=="INT64" and s is not None and s.has_min_max and
        type(s.min) is int and type(s.max) is int and s.min<=s.max,"INDEX_MINMAX_UNAVAILABLE")
    return s.min<=ID<=s.max
def summary_paths(md,schema):
    need(schema.field("source_id").type==pa.int64(),"SOURCE_ID_TYPE")
    need(md.num_row_groups>0,"EMPTY_SUMMARY")
    result={}
    for i in range(md.num_row_groups):
        g=md.row_group(i);path=safe_path(col(g,"source_id").file_path)
        need(all(g.column(j).file_path==path for j in range(g.num_columns)),"ROWGROUP_PATH")
        result.setdefault(path,[]).append(g)
    return result

def signature(g):
    d=g.to_dict()
    for c in d["columns"]:c.pop("file_path",None)
    return d

class Sparse(io.RawIOBase):
    def __init__(self,total,chunks):self.total=total;self.chunks=sorted(chunks);self.pos=0
    def readable(self):return True
    def seekable(self):return True
    def tell(self):return self.pos
    def seek(self,offset,whence=0):
        self.pos=(offset if whence==0 else self.pos+offset if whence==1 else self.total+offset)
        need(0<=self.pos<=self.total,"SPARSE_SEEK");return self.pos
    def read(self,n=-1):
        need(n>=0 and self.pos+n<=self.total,"SPARSE_READ")
        end=self.pos+n;out=bytearray()
        while self.pos<end:
            candidates=[(a,b) for a,b in self.chunks if a<=self.pos<a+len(b)]
            need(bool(candidates),"UNPLANNED_ARROW_READ")
            a,b=max(candidates,key=lambda x:x[0]+len(x[1]))
            take=min(end-self.pos,a+len(b)-self.pos)
            out+=b[self.pos-a:self.pos-a+take];self.pos+=take
        return bytes(out)
    def readinto(self,b):
        x=self.read(len(b));b[:len(x)]=x;return len(x)

def projected(t,path,md,schema,summary_groups,names,ident,chunks):
    need(md.num_row_groups==len(summary_groups),"ROWGROUP_COUNT")
    for i,g in enumerate(summary_groups):
        need(signature(md.row_group(i))==signature(g),"ROWGROUP_METADATA_MISMATCH")
    selected=[i for i in range(md.num_row_groups) if candidate(md.row_group(i))]
    ranges=[];decompressed=0
    for i in selected:
        g=md.row_group(i)
        for name in names:
            c=col(g,name)
            start=min(v for v in (c.dictionary_page_offset,c.data_page_offset) if v is not None)
            n=c.total_compressed_size
            need(start>=4 and n>0 and start+n<=chunks[1][0] and c.total_uncompressed_size>0,"CHUNK_EXTENT")
            decompressed+=c.total_uncompressed_size
            ranges.append((start,start+n-1))
    need(decompressed<=MEM,"DECOMPRESSED_BUDGET")
    ranges.sort()
    need(all(a>b0 for (_,b0),(a,_) in zip(ranges,ranges[1:])),"OVERLAPPING_CHUNKS")
    need(sum(b-a+1 for a,b in ranges)<=CAP-t.used,"PROJECTED_BUDGET")
    for a,b in ranges:
        raw,_=t.get(path,a,b,ident);chunks.append((a,raw))
    p=pq.ParquetFile(Sparse(ident[0],chunks),metadata=md,pre_buffer=False,buffer_size=0,
        page_checksum_verification=True,arrow_extensions_enabled=False)
    rows=[]
    for i in selected:
        tab=p.read_row_group(i,columns=list(names),use_threads=False)
        ix=pc.equal(tab["source_id"],pa.scalar(ID,type=pa.int64()))
        rows.extend(tab.filter(ix).to_pylist())
        need(len(rows)<=1,"DUPLICATE_SOURCE")
    return rows

def select(t,root,groups,names):
    rows=[]
    for path,gs in sorted(groups.items()):
        if not any(candidate(g) for g in gs):continue
        raw=footer(t,root+path)
        if root==MAIN:source_schema(raw[1])
        else:need(all(pa.types.is_integer(raw[1].field(n).type) for n in ('Norder','Npix')) and raw[1].field('source_id').type==pa.int64(),'INDEX_FIELDS')
        rows.extend(projected(t,root+path,raw[0],raw[1],gs,names,raw[2],raw[3]))
        need(len(rows)<=1,"DUPLICATE_SOURCE")
    need(len(rows)==1,"SOURCE_NOT_FOUND")
    return rows[0]

def leaf_matches(path,order,pixel):
    prefix=f"Norder={order}/Dir={(pixel//10000)*10000}/Npix={pixel}"
    return path==prefix+".parquet" or path.startswith(prefix+"/")

def source_schema(schema):
    found=h.yaml_declarations((schema.metadata or {}).get(b"table_meta_yaml"))
    for name in h.FIELDS:
        field=schema.field(name);need(field.type==h.expected_type(name),"FIELD_TYPE")
        item=found.get(name)
        try:
            status=h.unit_status(field,item)
            need(status=='DECLARED' or h.units(name)==h.DIM,'UNIT_UNDECLARED')
        except h.Fail as e:
            # Only exact observed provider spelling, named G flux fields, YAML declaration.
            if not (str(e)=="UNIT_CONFLICT" and name in h.EXTRA and item is not None and
                item.get("unit")=="'electron'.s**-1" and not any(k in (field.metadata or {}) for k in (b"unit",b"units"))):raise
    return True

def check_row(r):
    need(r["source_id"]==ID and r["designation"]==f"Gaia DR3 {ID}" and type(r["solution_id"]) is int and r["solution_id"]>0,"IDENTITY")
    need(r["ref_epoch"]==2016.0 and r["astrometric_params_solved"] in (31,95),"ASTROMETRY_SCOPE")
    names=("ra","dec","parallax","pmra","pmdec")
    need(all(type(r[n]) is float and math.isfinite(r[n]) and type(r[n+"_error"]) is float and math.isfinite(r[n+"_error"]) and r[n+"_error"]>0 for n in names),"ASTROMETRY_VALUES")
    need(0<=r["ra"]<360 and -90<=r["dec"]<=90,"COORDINATES")
    corr=np.eye(5)
    for k,(i,j) in zip(h.CORRS,[(i,j) for i in range(5) for j in range(i+1,5)]):
        v=r[k];need(type(v) is float and math.isfinite(v) and abs(v)<=1,"CORRELATION")
        corr[i,j]=corr[j,i]=v
    err=np.array([r[n+"_error"] for n in names])
    need(np.linalg.eigvalsh(corr)[0]>0 and np.linalg.eigvalsh(corr*np.outer(err,err))[0]>0,"COVARIANCE_NOT_PD")
    rv,er=r["radial_velocity"],r["radial_velocity_error"]
    need((rv is None and er is None) or (type(rv) is float and type(er) is float and math.isfinite(rv) and math.isfinite(er) and er>0),"RV_PAIR")
    need(all(type(r[n]) is float and math.isfinite(r[n]) for n in ("ruwe","phot_g_mean_mag",*h.EXTRA)) and
        r["ruwe"]>0 and all(r[n]>0 for n in h.EXTRA),"PHOTOMETRY")
    need(type(r["duplicated_source"]) is bool and type(r["non_single_star"]) is int,"FLAGS")
    return {"covariance_5x5_positive_definite":True,"radial_velocity_pair":"NULL" if rv is None else "FINITE","full_6d_covariance_claim":False}

def conduct(t):
    md,sc,_,_=footer(t,INDEX+"_metadata",True)
    groups=summary_paths(md,sc)
    need(all(pa.types.is_integer(sc.field(n).type) for n in ("Norder","Npix")),"INDEX_FIELDS")
    idx=select(t,INDEX,groups,("source_id","Norder","Npix"))
    order,pixel=idx["Norder"],idx["Npix"]
    need(type(order) is int and type(pixel) is int and 0<=order<=29 and 0<=pixel<12*4**order,"INDEX_PIXEL")
    md,sc,_,_=footer(t,MAIN+"_metadata",True);source_schema(sc)
    groups=summary_paths(md,sc)
    candidates={k:v for k,v in groups.items() if any(candidate(g) for g in v)}
    need(bool(candidates) and all(leaf_matches(k,order,pixel) for k in candidates),"INDEX_MAIN_DISAGREEMENT")
    r=select(t,MAIN,candidates,h.FIELDS)
    result=check_row(r)
    result.update(source_query_permitted=False,public_example_rows=1,selected_row_sha256=h.sha(json.dumps(r,sort_keys=True,allow_nan=False).encode()))
    return result

def main():
    t=Transport()
    try:
        # A selected public example only; do not emit source values or unrelated rows.
        result=conduct(t);result.update(outcome="PUBLIC_EXAMPLE_VERIFIED",requests=t.requests,bytes_reserved=t.used,receipts=t.receipts)
        print(json.dumps(result,sort_keys=True))
    except h.Fail as e:
        print(json.dumps({"outcome":str(e),"requests":t.requests,"bytes_reserved":t.used,"receipts":t.receipts,"source_query_permitted":False},sort_keys=True));raise SystemExit(1)
    except Exception:
        print(json.dumps({"outcome":"TRANSPORT_OR_RUNTIME_FAILURE","requests":t.requests,"bytes_reserved":t.used,"receipts":t.receipts,"source_query_permitted":False},sort_keys=True));raise SystemExit(1)
if __name__=="__main__":main()
