"""Private local-only bulk HATS access. No roster or source values in stdout."""
import argparse,bisect,hashlib,json,math,os,pathlib,re,signal,sqlite3,stat,sys,time
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"mast-gaia-hats-partition-list-v1"))
import partition_row as z
import pyarrow as pa
import pyarrow.compute as pc
import pyarrow.parquet as pq
q=z.q;h=q.h;need=q.need
def canon(x):return json.dumps(x,sort_keys=True,separators=(",",":"),allow_nan=False)
def digest(x):return h.sha(canon(x).encode())
def roster(path):
    fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW)
    with os.fdopen(fd,"rb") as f:
        s=os.fstat(f.fileno());need(stat.S_ISREG(s.st_mode) and not s.st_mode&0o077 and s.st_size<=8192,"PRIVATE_INPUT_PERMISSIONS")
        raw=f.read()
    ids=raw.decode("ascii").splitlines()
    need(0<len(ids)<=284 and all(re.fullmatch(r"[1-9][0-9]{0,18}",i) and int(i)<=2**63-1 for i in ids),"ID_ROSTER")
    vals=sorted(map(int,ids));need(len(set(vals))==len(vals),"DUPLICATE_INPUT")
    return vals,h.sha(raw)
class Journal:
    def __init__(self,path,identity,byte_limit,request_limit):
        need(path.parent.is_dir() and not path.parent.stat().st_mode&0o077,"PRIVATE_DIR_PERMISSIONS")
        need(not path.is_symlink(),"JOURNAL_SYMLINK")
        if path.exists():need(not path.stat().st_mode&0o077,"JOURNAL_PERMISSIONS")
        self.db=sqlite3.connect(path)
        self.db.execute("PRAGMA journal_mode=DELETE");self.db.execute("PRAGMA synchronous=FULL")
        self.db.executescript("create table if not exists meta(k text primary key,v text not null);create table if not exists units(k text primary key, payload text not null, sha text not null);")
        self.binding=identity;self.byte_limit=byte_limit;self.request_limit=request_limit
        with self.db:
            row=self.db.execute("select v from meta where k='binding'").fetchone()
            expected=canon([identity,byte_limit,request_limit])
            if row is None:
                self.db.executemany("insert into meta values (?,?)",[("binding",expected),("bytes","0"),("requests","0")])
            else:need(row[0]==expected,"RESUME_BINDING")
    def usage(self):
        rows=dict(self.db.execute("select k,v from meta"));return int(rows["bytes"]),int(rows["requests"])
    def reserve(self,n):
        with self.db:
            self.db.execute("BEGIN IMMEDIATE");b,r=self.usage()
            need(n>0 and b+n<=self.byte_limit and r+1<=self.request_limit,"PERSISTENT_BUDGET")
            self.db.executemany("update meta set v=? where k=?",[(str(b+n),"bytes"),(str(r+1),"requests")])
    def put(self,key,payload):
        encoded=canon(payload)
        with self.db:self.db.execute("insert into units values (?,?,?)",(key,encoded,h.sha(encoded.encode())))
    def get(self,key):
        row=self.db.execute("select payload,sha from units where k=?",(key,)).fetchone()
        if row is None:return None
        need(h.sha(row[0].encode())==row[1],"JOURNAL_CORRUPTION")
        return json.loads(row[0])
class Transport(z.ListedTransport):
    def __init__(self,j):super().__init__();self.j=j
    def get(self,path,start,stop=None,identity=None):
        self.j.reserve(8 if stop is None else stop-start+1)
        return super().get(path,start,stop,identity)
    def list_page(self,prefix,token):
        self.j.reserve(min(z.PAGE_CAP,q.CAP-self.used))
        return super().list_page(prefix,token)
def ids_in(g,ids):
    c=q.col(g,"source_id");s=c.statistics
    need(c.physical_type=="INT64" and s is not None and s.has_min_max and type(s.min) is int and type(s.max) is int and s.min<=s.max,"INDEX_MINMAX_UNAVAILABLE")
    return ids[bisect.bisect_left(ids,s.min):bisect.bisect_right(ids,s.max)]
def projected(t,path,raw,groups,names,ids):
    md,sc,ident,chunks=raw
    need(md.num_row_groups==len(groups),"ROWGROUP_COUNT")
    for i,g in enumerate(groups):need(q.signature(md.row_group(i))==q.signature(g),"ROWGROUP_METADATA_MISMATCH")
    selected=[(i,ids_in(md.row_group(i),ids)) for i in range(md.num_row_groups)]
    ranges=[];decomp=0
    for i,matches in selected:
        if not matches:continue
        g=md.row_group(i)
        for name in names:
            c=q.col(g,name);start=min(v for v in (c.dictionary_page_offset,c.data_page_offset) if v is not None);n=c.total_compressed_size
            need(start>=4 and n>0 and start+n<=chunks[1][0] and c.total_uncompressed_size>0,"CHUNK_EXTENT")
            decomp+=c.total_uncompressed_size;ranges.append((start,start+n-1))
    need(decomp<=q.MEM-t.decompressed,"AGGREGATE_DECOMPRESSED_BUDGET");t.decompressed+=decomp
    ranges.sort();need(all(a>b0 for (_,b0),(a,_) in zip(ranges,ranges[1:])),"OVERLAPPING_CHUNKS")
    need(sum(b-a+1 for a,b in ranges)<=q.CAP-t.used and t.requests+len(ranges)<=256,"PROJECTED_BUDGET")
    for a,b in ranges:
        raw,_=t.get(path,a,b,ident);chunks.append((a,raw))
    p=pq.ParquetFile(q.Sparse(ident[0],chunks),metadata=md,pre_buffer=False,buffer_size=0,page_checksum_verification=True,arrow_extensions_enabled=False)
    rows=[]
    for i,matches in selected:
        if not matches:continue
        tab=p.read_row_group(i,columns=list(names),use_threads=False)
        rows.extend(tab.filter(pc.is_in(tab["source_id"],value_set=pa.array(matches,type=pa.int64()))).to_pylist())
    return rows
def source_quality(row):
    # Same published-example validator with identity parameterized (no global ID mutation).
    sid=row["source_id"]
    try:
        need(type(sid) is int and row["designation"]==f"Gaia DR3 {sid}","IDENTITY")
        # Exact existing check adapted by passing a local identity for the same predicates below.
        return dict(validate_row(row,sid),status="COVARIANCE_VERIFIED_METADATA_ONLY")
    except h.Fail as e:return {"status":str(e),"covariance_verified":False}
def index_unit(t,path,groups,ids):
    names=("source_id","Norder","Npix");raw=q.footer(t,q.INDEX+path)
    need(raw[1].field("source_id").type==pa.int64() and all(pa.types.is_integer(raw[1].field(n).type) for n in names[1:]),"INDEX_FIELDS")
    rows=projected(t,q.INDEX+path,raw,groups,names,ids)
    for r in rows:
        a,b=r["Norder"],r["Npix"];need(type(a) is int and type(b) is int and 0<=a<=29 and 0<=b<12*4**a,"INDEX_PIXEL")
    return rows
def main_unit(t,order,pixel,ids):
    files=z.list_partition(t,order,pixel);rows=[]
    for path,ident in sorted(files.items()):
        raw=q.footer(t,q.MAIN+path);need(raw[2]==ident,"LIST_REVISION_MISMATCH")
        md,sc=raw[:2];q.source_schema(sc)
        need(sc.field("source_id").type==pa.int64() and md.num_row_groups>0,"LEAF_SCHEMA")
        groups=[md.row_group(i) for i in range(md.num_row_groups)]
        for g in groups:need(all(not g.column(j).file_path for j in range(g.num_columns)),"EXTERNAL_LEAF_CHUNK")
        if any(ids_in(g,ids) for g in groups):rows.extend(projected(t,q.MAIN+path,raw,groups,h.FIELDS,ids))
    # Every listed leaf has been inspected before claiming absence/completeness.
    found={i:[] for i in ids}
    for r in rows:found[r["source_id"]].append(r)
    result=[]
    for i,rs in found.items():
        if len(rs)!=1:result.append({"source_id":str(i),"status":"ABSENT" if not rs else "DUPLICATE","rows":len(rs)})
        else:
            r=rs[0]
            # Nulls are explicit; nonfinite values are represented as null plus field names, never converted silently.
            bad=sorted(k for k,v in r.items() if isinstance(v,float) and not math.isfinite(v))
            quality=source_quality(r)
            clean={k:(None if k in bad else str(v) if k in ("source_id","solution_id") else v) for k,v in r.items()}
            result.append({"source_id":str(i),"status":"ROW_RETRIEVED","row":clean,"nonfinite_fields":bad,"quality":quality})
    return {"rows":result,"listing":[[p,i[0],i[1]] for p,i in sorted(files.items())]}
def timed(fn):
    def timeout(*_):raise h.Fail('UNIT_WALL_TIMEOUT')
    previous=signal.signal(signal.SIGALRM,timeout);signal.setitimer(signal.ITIMER_REAL,90)
    try:return fn()
    finally:signal.setitimer(signal.ITIMER_REAL,0);signal.signal(signal.SIGALRM,previous)
def unit(j,key,fn):
    prior=j.get(key)
    if prior is not None:return prior["result"]
    t=Transport(j)
    try:result=timed(lambda:fn(t))
    except h.Fail as e:
        # Persist an immutable attempt receipt without claiming unit completion.
        j.put("failure:"+key+":"+str(j.usage()[1]),{"status":str(e),"receipts":t.receipts});raise
    except Exception:
        j.put("failure:"+key+":"+str(j.usage()[1]),{"status":"RUNTIME_FAILURE","receipts":t.receipts});raise
    j.put(key,{"result":result,"receipts":t.receipts,"unit_bytes":t.used,"unit_requests":t.requests,"decompressed":t.decompressed})
    return result
def execute(j,ids):
    final=j.get('final')
    if final is not None:
        need(sorted(int(x['source_id']) for x in final)==ids,'FINAL_IDENTITY')
        return summarize(final)
    # Revalidate small global *index* summary against exact stored identity before resume.
    t=Transport(j);md,sc,ident,_=timed(lambda:q.footer(t,q.INDEX+"_metadata",True))
    bound={"identity":list(ident),"receipts":t.receipts}
    prior=j.get("index-summary")
    if prior is None:j.put("index-summary",bound)
    else:need(prior==bound,"INDEX_REVISION_CHANGED")
    groups=q.summary_paths(md,sc)
    names=("Norder","Npix");need(all(pa.types.is_integer(sc.field(n).type) for n in names),"INDEX_FIELDS")
    found={i:[] for i in ids}
    for path,gs in sorted(groups.items()):
        targets=sorted(set(x for g in gs for x in ids_in(g,ids)))
        if not targets:continue
        key="index:"+digest([path,list(map(str,targets))])
        rows=unit(j,key,lambda t:index_unit(t,path,gs,targets))
        for r in rows:found[r["source_id"]].append(r)
    partitions={};decisions=[]
    for i,rows in found.items():
        if len(rows)!=1:decisions.append({"source_id":str(i),"status":"INDEX_ABSENT" if not rows else "INDEX_DUPLICATE"})
        else:
            r=rows[0];partitions.setdefault((r["Norder"],r["Npix"]),[]).append(i)
    for (a,b),targets in sorted(partitions.items()):
        key="main:"+digest([a,b,list(map(str,targets))])
        result=unit(j,key,lambda t:main_unit(t,a,b,targets))
        decisions.extend(result["rows"])
    need(len(decisions)==len(ids),"INCOMPLETE_ACCOUNTING")
    prior=j.get("final")
    if prior is None:j.put("final",decisions)
    else:need(prior==decisions,"FINAL_MISMATCH")
    return summarize(decisions)
def summarize(decisions):
    counts={}
    for x in decisions:counts[x["status"]]=counts.get(x["status"],0)+1
    return {"status":"BULK_RETRIEVAL_COMPLETE","counts":counts,"covariance_verified":sum(x.get("quality",{}).get("covariance_5x5_positive_definite") is True for x in decisions)}
def main():
    os.umask(0o077)
    ap=argparse.ArgumentParser();ap.add_argument("--private-id-file",required=True);ap.add_argument("--private-db",required=True)
    ap.add_argument("--max-bytes",type=int,required=True);ap.add_argument("--max-requests",type=int,required=True)
    args=ap.parse_args()
    try:
        ids,roster_sha=roster(args.private_id_file)
        # Bind exact executable and all imported provider/validation modules.
        need(args.max_bytes>0 and args.max_requests>0,'INVALID_BUDGET')
        source_sha=digest([h.sha(pathlib.Path(v.__file__).read_bytes()) for v in (sys.modules[__name__],z,q,h)]+[sys.version,pa.__version__,q.np.__version__,h.yaml.__version__])
        j=Journal(pathlib.Path(args.private_db),[roster_sha,source_sha],args.max_bytes,args.max_requests)
        result=execute(j,ids);result.update(reserved_bytes=j.usage()[0],reserved_requests=j.usage()[1])
        print(canon(result))
    except h.Fail as e:
        report={"status":str(e),"complete":False}
        if 'j' in locals():report.update(reserved_bytes=j.usage()[0],reserved_requests=j.usage()[1],completed_units=j.db.execute("select count(*) from units where k like 'index:%' or k like 'main:%'").fetchone()[0])
        print(canon(report));raise SystemExit(1)
    except Exception:print(canon({"status":"PRIVATE_RUNTIME_FAILURE","complete":False}));raise SystemExit(1)

def validate_row(r,ID):
    need(r["source_id"]==ID and r["designation"]==f"Gaia DR3 {ID}" and type(r["solution_id"]) is int and r["solution_id"]>0,"IDENTITY")
    need(r["ref_epoch"]==2016.0 and r["astrometric_params_solved"] in (31,95),"ASTROMETRY_SCOPE")
    names=("ra","dec","parallax","pmra","pmdec")
    need(all(type(r[n]) is float and math.isfinite(r[n]) and type(r[n+"_error"]) is float and math.isfinite(r[n+"_error"]) and r[n+"_error"]>0 for n in names),"ASTROMETRY_VALUES")
    need(0<=r["ra"]<360 and -90<=r["dec"]<=90,"COORDINATES")
    corr=q.np.eye(5)
    for k,(i,j) in zip(h.CORRS,[(i,j) for i in range(5) for j in range(i+1,5)]):
        v=r[k];need(type(v) is float and math.isfinite(v) and abs(v)<=1,"CORRELATION")
        corr[i,j]=corr[j,i]=v
    err=q.np.array([r[n+"_error"] for n in names])
    need(q.np.linalg.eigvalsh(corr)[0]>0 and q.np.linalg.eigvalsh(corr*q.np.outer(err,err))[0]>0,"COVARIANCE_NOT_PD")
    rv,er=r["radial_velocity"],r["radial_velocity_error"]
    need((rv is None and er is None) or (type(rv) is float and type(er) is float and math.isfinite(rv) and math.isfinite(er) and er>0),"RV_PAIR")
    need(all(type(r[n]) is float and math.isfinite(r[n]) for n in ("ruwe","phot_g_mean_mag",*h.EXTRA)) and
        r["ruwe"]>0 and all(r[n]>0 for n in h.EXTRA),"PHOTOMETRY")
    need(type(r["duplicated_source"]) is bool and type(r["non_single_star"]) is int,"FLAGS")
    return {"covariance_5x5_positive_definite":True,"radial_velocity_pair":"NULL" if rv is None else "FINITE","full_6d_covariance_claim":False}

if __name__=='__main__':main()
