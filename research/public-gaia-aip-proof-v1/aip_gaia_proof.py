"""Fixed public AIP authenticated mirror research proof. Reuses pinned Gaia V2 validators.
No automatic fallback or target input; metadata must pass before any lookup.
"""
import argparse,json,math,sys,pathlib,time,os,re,ssl,socket,hashlib,urllib.request,urllib.parse,urllib.error


BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
sys.path.insert(0,str(BASE.parent/"public-gaia-source-proof-v1"))
import public_gaia_proof as g
import aip_association_custody as custody

PRIOR_COUNT="39e44bf350b81d6ec3b3c1ad145548058977f5d5eff74bfcec1f19c2a51685ea"
PRIOR_FULL="638d455c1fb236ec90dc8cd167591053436ea24c09f1509bff321eed8bc6ef52"
COUNT_PREFIX="SELECT d.source_id AS dr2_source_id,COUNT(n.dr3_source_id) AS candidate_count"
FULL_PREFIX="SELECT d.source_id AS dr2_source_id,n.dr3_source_id,n.angular_distance,n.magnitude_difference,n.proper_motion_propagation,d.ra AS dr2_ra,d.dec AS dr2_dec,d.ref_epoch AS dr2_ref_epoch,d.phot_g_mean_mag AS dr2_phot_g_mean_mag"

def prior_match(base):
    def digest(query):
        return hashlib.sha256(urllib.parse.urlencode({"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","MAXREC":"2","QUERY":query}).encode("ascii")).hexdigest()
    g.need(digest(COUNT_PREFIX+base+" GROUP BY d.source_id")==PRIOR_COUNT and digest(FULL_PREFIX+base)==PRIOR_FULL,"ROW_SCOPE")

AIP="https://gaia.aip.de/tap/sync"
SCOPE="FIXED_PUBLIC_FIXTURE_AIP_DR2_DR3_SOURCE_EVIDENCE"

def aip_post(params,media,deadline,c,token):
    endpoint=AIP
    g.need(isinstance(token,str) and re.fullmatch(r"[!-~]{1,2048}",token),"LOCAL_FAIL")
    left=deadline-time.monotonic();g.need(left>0,"TIMEOUT")
    body=urllib.parse.urlencode(params).encode("ascii")
    req=urllib.request.Request(endpoint,method="POST",data=body,
        headers={"Accept":",".join(media),"Accept-Encoding":"identity","Content-Type":"application/x-www-form-urlencoded",
                 "User-Agent":"SINTESYS-public-fixture-research/1","Authorization":"Token "+token})
    op=urllib.request.build_opener(urllib.request.ProxyHandler({}),g.NoRedirect(),
        urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    c["official_requests"]+=1
    try:
        with op.open(req,timeout=min(45.,left)) as r:
            g.need(r.geturl()==endpoint,"REDIRECT")
            g.need(r.status==200,"HTTP_OTHER")
            g.need(r.headers.get_content_type() in media and r.headers.get("Content-Encoding","identity").lower()=="identity","MEDIA_TYPE")
            length=r.headers.get("Content-Length")
            if length is not None:g.need(length.isascii() and length.isdecimal() and int(length)<=g.LIMIT,"SIZE_LIMIT")
            data=r.read(g.LIMIT+1)
            g.need(len(data)<=g.LIMIT,"SIZE_LIMIT")
            g.need(length is None or len(data)==int(length),"TRANSPORT")
            g.need(time.monotonic()<=deadline,"TIMEOUT")
            c["verified_response_receipts"].append({"provider":"AIP_DR3_TAP",
                "request_sha256":hashlib.sha256(body).hexdigest(),"response_sha256":hashlib.sha256(data).hexdigest(),
                "response_bytes":len(data),"http_status":200})
            return data
    except urllib.error.HTTPError as e:
        try:
            if e.code in (429,503):
                c["retry_after_header_present"]=bool(e.headers.get("Retry-After"))
                # No in-run retry. Any future request must respect provider
                # Retry-After; no fallback to evade throttling.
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

def tap(query,names,maxrec,deadline,c,token):
    g.need(type(maxrec) is int and maxrec>0,"LOCAL_FAIL")
    raw=aip_post({"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","MAXREC":str(maxrec),"QUERY":query},
        ("application/x-votable+xml","text/xml","application/xml"),deadline,c,token)
    return g.votable(raw,names)

def counters():
    c=g.counters()
    c["scope"]=SCOPE
    c["aip_metadata_preflight_complete"]=False
    c["prior_esa_dr2_query_hashes_match"]=False
    c["sealed_association"]=None
    return c

def conduct(c,deadline,token,seal,prior_match):
    # Token only lives in local argument; MAST uses separate reviewed transport.
    g.need("GAIA" not in os.environ,"LOCAL_FAIL")
    # No public TIC, Gaia source, or candidate query until metadata succeeds.
    nfields=sum(map(len,g.TABLES.values()))
    g.need(nfields==41,"LOCAL_FAIL")
    query=g.metadata_query()
    prefix="SELECT table_name,column_name,datatype,unit "
    g.need(query.startswith(prefix),"LOCAL_FAIL")
    counted,cf=tap("SELECT COUNT(*) AS candidate_count "+query[len(prefix):],("candidate_count",),2,deadline,c,token)
    g.verify_fields(cf,{"candidate_count":"candidate_count"})
    g.need(len(counted)==1 and type(counted[0]["candidate_count"]) is int and counted[0]["candidate_count"]==nfields,"TAP_SCHEMA")
    rows,fields=tap(query,("table_name","column_name","datatype","unit"),nfields+1,deadline,c,token)
    g.need(len(rows)==nfields,"TAP_SCHEMA")
    g.need(all(fields[k].get("datatype") in ("char","unicodeChar") for k in fields),"TAP_DATATYPE")
    g.metadata(rows)
    c["metadata_fields_verified"]=nfields
    c["aip_metadata_preflight_complete"]=True
    req={"service":"Mast.Catalogs.Filtered.Tic","format":"json","pagesize":500,"page":1,
         "params":{"columns":"ID,version,GAIA,ra,dec,pmRA,pmDEC,contratio,disposition,Tmag",
                   "filters":[{"paramName":"ID","values":[g.TIC]}]}}
    dr2,warning=g.tic_reference(g.post(g.MAST,{"request":json.dumps(req,separators=(",",":"))},
        ("application/json","text/json"),deadline,c))
    g.need(c["verified_response_receipts"][-1]["request_sha256"]=="fe375a79eec868b2961c6d0b7ba87a01efff83c27669a0f453e6313cd9ceb9c0","ROW_SCOPE")
    c["public_tic_identity_verified"]=True;c["tic_duplicate_or_split_warning"]=warning
    base=" FROM gaiadr2.gaia_source AS d LEFT OUTER JOIN gaiadr3.dr2_neighbourhood AS n ON n.dr2_source_id=d.source_id WHERE d.source_id="+str(dr2)
    prior_match(base)
    c["prior_esa_dr2_query_hashes_match"]=True
    rows,fields=tap("SELECT d.source_id AS dr2_source_id,COUNT(n.dr3_source_id) AS candidate_count"+base+" GROUP BY d.source_id",
        ("dr2_source_id","candidate_count"),2,deadline,c,token)
    n=g.count_result(rows,fields,dr2)
    rows,fields=tap("SELECT d.source_id AS dr2_source_id,n.dr3_source_id,n.angular_distance,n.magnitude_difference,n.proper_motion_propagation,"
        "d.ra AS dr2_ra,d.dec AS dr2_dec,d.ref_epoch AS dr2_ref_epoch,d.phot_g_mean_mag AS dr2_phot_g_mean_mag"+base,
        g.BRIDGE_NAMES,max(1,n)+1,deadline,c,token)
    bridge=g.bridge_result(rows,fields,dr2,n);c["bridge_complete"]=True;c["candidate_count"]=n
    if not bridge:raise g.Gate("NO_CATALOGUE_LINK")
    g.need(n==1,"BRIDGE_INCOMPLETE")
    seal(dr2,bridge[0],c)
    ids=sorted(g.exact_long(r["dr3_source_id"]) for r in bridge)
    rows,fields=tap("SELECT "+",".join(g.SOURCE)+" FROM gaiadr3.gaia_source WHERE source_id IN ("+",".join(map(str,ids))+")",
        g.SOURCE,len(ids)+1,deadline,c,token)
    sources=g.source_result(rows,fields,bridge);c["source_rows_verified"]=len(sources)
    diffs=[]
    for r in bridge:
        s=sources[g.exact_long(r["dr3_source_id"])]
        c["formal_5d_covariance_valid"]+=int(g.covariance_valid(s))
        c["rv_value_and_error_present"]+=int(g.finite(s["radial_velocity"]) and g.finite(s["radial_velocity_error"]) and s["radial_velocity_error"]>0)
        d=g.relation_delta_mas(r,s)
        if d is not None and math.isfinite(d):diffs.append(abs(d))
    c["linear_epoch_relation_diagnostics"]=len(diffs)
    c["linear_epoch_max_abs_difference_mas"]=max(diffs) if diffs else None
    c["outcome"]="CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE" if c["formal_5d_covariance_valid"]==n else "CANDIDATE_ROWS_COMPLETE_COVARIANCE_UNRESOLVED"

STAGE_NAME="association-stage.json"
def write_stage(out,c):
    # The association survives a later hard timeout; verify original fixture
    # immediately now, not only after the final source query.
    g.fixture_proof()
    g.need(c["bridge_complete"] and c["candidate_count"]==1 and c["prior_esa_dr2_query_hashes_match"],"LOCAL_FAIL")
    receipt={"sealed_association":c["sealed_association"],"bridge_complete":True,"candidate_count":1,
        "prior_esa_dr2_query_hashes_match":True,"fixture_pre_post_bridge_verified":True}
    data=(json.dumps(receipt,sort_keys=True,allow_nan=False)+"\n").encode()
    fd=os.open(out,os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW)
    try:
        path=".association-stage.partial"
        f=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL|os.O_NOFOLLOW,0o600,dir_fd=fd)
        try:
            with os.fdopen(f,"wb") as stream:
                stream.write(data);stream.flush();os.fsync(stream.fileno())
            os.link(path,STAGE_NAME,src_dir_fd=fd,dst_dir_fd=fd,follow_symlinks=False)
        finally:os.unlink(path,dir_fd=fd)
        os.fsync(fd)
    finally:os.close(fd)
    g.need(verify_stage(out,None),"LOCAL_FAIL")

def verify_stage(out,aggregate):
    out=pathlib.Path(out);f=out/custody.FILENAME;p=out/STAGE_NAME
    if not p.exists() or not f.exists():return False
    g.need(not out.is_symlink() and f.is_file() and p.is_file() and not f.is_symlink() and not p.is_symlink(),"LOCAL_FAIL")
    g.need(p.stat().st_size<=4096 and f.stat().st_size==512,"LOCAL_FAIL")
    r=g.json_data(p.read_bytes());b=f.read_bytes();s=r["sealed_association"]
    g.need(set(r)=={"sealed_association","bridge_complete","candidate_count","prior_esa_dr2_query_hashes_match","fixture_pre_post_bridge_verified"} and r["bridge_complete"] is True and type(r["candidate_count"]) is int and r["candidate_count"]==1 and r["prior_esa_dr2_query_hashes_match"] is True and r["fixture_pre_post_bridge_verified"] is True,"LOCAL_FAIL")
    g.need(set(s)=={"encrypted_association_receipt_sha256","encrypted_association_receipt_bytes","association_provider","historical_esa_raw_identity_proven"} and type(s["encrypted_association_receipt_bytes"]) is int and s["encrypted_association_receipt_bytes"]==512 and len(b)==512 and s["association_provider"]=="AIP" and s["historical_esa_raw_identity_proven"] is False and hashlib.sha256(b).hexdigest()==s["encrypted_association_receipt_sha256"],"LOCAL_FAIL")
    if aggregate is not None and pathlib.Path(aggregate).exists() and pathlib.Path(aggregate).stat().st_size:
        q=pathlib.Path(aggregate);g.need(q.is_file() and not q.is_symlink() and q.stat().st_size<=65536,"LOCAL_FAIL")
        a=g.json_data(q.read_bytes())
        g.need(a["sealed_association"]==s and a["bridge_complete"] is True and type(a["candidate_count"]) is int and a["candidate_count"]==1 and a["prior_esa_dr2_query_hashes_match"] is True,"LOCAL_FAIL")
    return True

def live_guard():
    # Reuse exact reviewed immediate-parent/sole marker guard in the new
    # research-only directory; its checks use BASE dynamically.
    prev=g.BASE
    g.BASE=BASE
    try:return g.live_guard()
    finally:g.BASE=prev

def main():
    token=os.environ.pop("GAIA",None)
    parser=argparse.ArgumentParser()
    parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c=counters();c["exact_public_fits_identity_pre_post_verified"]=False
    try:
        live_guard()
        g.fixture_proof()
        g.need(isinstance(token,str) and re.fullmatch(r"[!-~]{1,2048}",token),"LOCAL_FAIL")
        pem=BASE/"association_public.pem"
        out=pathlib.Path(os.environ["RUNNER_TEMP"])/"sintesys-aip-association"
        out.mkdir(mode=0o700,exist_ok=False)
        custody.preflight(pem)
        started=int(time.time())
        def seal(dr2,row,c):
            c["sealed_association"]=custody.seal(pem,tic=g.TIC,dr2=dr2,dr3=g.exact_long(row["dr3_source_id"]),utc_start=started,tic_lookup_response_sha=c["verified_response_receipts"][2]["response_sha256"],aip_bridge_request_sha=c["verified_response_receipts"][-1]["request_sha256"],aip_bridge_response_sha=c["verified_response_receipts"][-1]["response_sha256"],prior_esa_count_sha=PRIOR_COUNT,prior_esa_full_sha=PRIOR_FULL,output_dir=out)
            write_stage(out,c)
        try:conduct(c,time.monotonic()+300,token,seal,prior_match)
        finally:
            g.fixture_proof();c["exact_public_fits_identity_pre_post_verified"]=True
    except g.Gate as e:c["outcome"]=e.code
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"] in ("CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE","CANDIDATE_ROWS_COMPLETE_COVARIANCE_UNRESOLVED") else 1
if __name__=="__main__":raise SystemExit(main())
