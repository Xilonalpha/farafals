"""Fixed public ARI mirror research proof. Reuses pinned Gaia V2 validators.
No automatic fallback or target input; metadata must pass before any lookup.
"""
import argparse,json,math,sys,pathlib,time
from contextlib import contextmanager

BASE=pathlib.Path(__file__).resolve().parent
ROOT=BASE.parents[1]
sys.path.insert(0,str(BASE.parent/"public-gaia-source-proof-v1"))
import public_gaia_proof as g

ARI="https://gaia.ari.uni-heidelberg.de/tap/sync"
SCOPE="FIXED_PUBLIC_FIXTURE_ARI_DR2_DR3_SOURCE_EVIDENCE"

@contextmanager
def exact_ari():
    # The reviewed V2 transport accepts precisely MAST and its one pinned
    # Gaia endpoint. This dedicated proof sets only the documented ARI URL.
    # ARI VOSI uses spaced division syntax; preserve all other strict units.
    endpoint,pm,rv=g.ESA,g.PM,g.RV
    g.ESA=ARI
    g.PM=pm|{"mas / yr"}
    g.RV=rv|{"km / s"}
    try:yield
    finally:g.ESA=endpoint;g.PM=pm;g.RV=rv

def tap(query,names,maxrec,deadline,c):
    g.need(isinstance(maxrec,int) and not isinstance(maxrec,bool) and maxrec>0,"LOCAL_FAIL")
    raw=g.post(ARI,{"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","MAXREC":str(maxrec),"QUERY":query},
        ("application/x-votable+xml","text/xml","application/xml"),deadline,c)
    # Reuse V2 bounded transport; correct its provider label before parsing.
    if c["verified_response_receipts"]:
        last=c["verified_response_receipts"][-1]
        g.need(last["provider"]=="ESA_DR3_TAP","LOCAL_FAIL")
        last["provider"]="ARI_DR3_TAP"
    return g.votable(raw,names)

def counters():
    c=g.counters()
    c["scope"]=SCOPE
    c["ari_metadata_preflight_complete"]=False
    return c

def conduct(c,deadline):
    with exact_ari():
        _conduct(c,deadline)

def _conduct(c,deadline):
    # No public TIC, Gaia source, or candidate query until metadata succeeds.
    nfields=sum(map(len,g.TABLES.values()))
    g.need(nfields==41,"LOCAL_FAIL")
    query=g.metadata_query()
    prefix="SELECT table_name,column_name,datatype,unit "
    g.need(query.startswith(prefix),"LOCAL_FAIL")
    counted,cf=tap("SELECT COUNT(*) AS candidate_count "+query[len(prefix):],("candidate_count",),2,deadline,c)
    g.verify_fields(cf,{"candidate_count":"candidate_count"})
    g.need(len(counted)==1 and type(counted[0]["candidate_count"]) is int and counted[0]["candidate_count"]==nfields,"TAP_SCHEMA")
    rows,fields=tap(query,("table_name","column_name","datatype","unit"),nfields+1,deadline,c)
    g.need(len(rows)==nfields,"TAP_SCHEMA")
    g.need(all(fields[k].get("datatype") in ("char","unicodeChar") for k in fields),"TAP_DATATYPE")
    g.metadata(rows)
    c["metadata_fields_verified"]=nfields
    c["ari_metadata_preflight_complete"]=True
    req={"service":"Mast.Catalogs.Filtered.Tic","format":"json","pagesize":500,"page":1,
         "params":{"columns":"ID,version,GAIA,ra,dec,pmRA,pmDEC,contratio,disposition,Tmag",
                   "filters":[{"paramName":"ID","values":[g.TIC]}]}}
    dr2,warning=g.tic_reference(g.post(g.MAST,{"request":json.dumps(req,separators=(",",":"))},
        ("application/json","text/json"),deadline,c))
    c["public_tic_identity_verified"]=True;c["tic_duplicate_or_split_warning"]=warning
    base=" FROM gaiadr2.gaia_source AS d LEFT OUTER JOIN gaiadr3.dr2_neighbourhood AS n ON n.dr2_source_id=d.source_id WHERE d.source_id="+str(dr2)
    rows,fields=tap("SELECT d.source_id AS dr2_source_id,COUNT(n.dr3_source_id) AS candidate_count"+base+" GROUP BY d.source_id",
        ("dr2_source_id","candidate_count"),2,deadline,c)
    n=g.count_result(rows,fields,dr2)
    rows,fields=tap("SELECT d.source_id AS dr2_source_id,n.dr3_source_id,n.angular_distance,n.magnitude_difference,n.proper_motion_propagation,"
        "d.ra AS dr2_ra,d.dec AS dr2_dec,d.ref_epoch AS dr2_ref_epoch,d.phot_g_mean_mag AS dr2_phot_g_mean_mag"+base,
        g.BRIDGE_NAMES,max(1,n)+1,deadline,c)
    bridge=g.bridge_result(rows,fields,dr2,n);c["bridge_complete"]=True;c["candidate_count"]=n
    if not bridge:raise g.Gate("NO_CATALOGUE_LINK")
    ids=sorted(g.exact_long(r["dr3_source_id"]) for r in bridge)
    rows,fields=tap("SELECT "+",".join(g.SOURCE)+" FROM gaiadr3.gaia_source WHERE source_id IN ("+",".join(map(str,ids))+")",
        g.SOURCE,len(ids)+1,deadline,c)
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

def live_guard():
    # Reuse exact reviewed immediate-parent/sole marker guard in the new
    # research-only directory; its checks use BASE dynamically.
    prev=g.BASE
    g.BASE=BASE
    try:return g.live_guard()
    finally:g.BASE=prev

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c=counters();c["exact_public_fits_identity_pre_post_verified"]=False
    try:
        live_guard()
        g.fixture_proof()
        try:conduct(c,time.monotonic()+300)
        finally:
            g.fixture_proof();c["exact_public_fits_identity_pre_post_verified"]=True
    except g.Gate as e:c["outcome"]=e.code
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["outcome"] in ("CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE","CANDIDATE_ROWS_COMPLETE_COVARIANCE_UNRESOLVED") else 1
if __name__=="__main__":raise SystemExit(main())
