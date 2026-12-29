"""Target-free CDS TAPVizieR Gaia DR3 schema proof; no source lookup."""
import argparse,json,pathlib,sys,time
from contextlib import contextmanager
BASE=pathlib.Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"public-gaia-source-proof-v1"))
import public_gaia_proof as g

CDS="https://tapvizier.cds.unistra.fr/TAPVizieR/tap/sync"
TABLE="I/355/gaiadr3"
# Documentation aliases, never substitute derived J2000 coordinates.
MAPPING=dict(zip((
    "Source","SolID","DR3Name","RA_ICRS","e_RA_ICRS","DE_ICRS","e_DE_ICRS",
    "Plx","e_Plx","pmRA","e_pmRA","pmDE","e_pmDE",
    "RADEcor","RAPlxcor","RApmRAcor","RApmDEcor","DEPlxcor","DEpmRAcor",
    "DEpmDEcor","PlxpmRAcor","PlxpmDEcor","pmRApmDEcor",
    "Solved","RV","e_RV","RUWE","Dup","NSS","Gmag"),
    tuple(k for k in g.SOURCE if k!="ref_epoch")))
# Scope-specific encoding: CDS ReadMe defines Dup as 0/1, not source identity.
INT={"UNSIGNEDBYTE","SHORT","INT","LONG","SMALLINT","INTEGER","BIGINT"}

def counters():
    c=g.counters()
    c.update(scope="CDS_GAIA_DR3_TARGET_FREE_SCHEMA_ONLY",schema_complete=False,
        table_identity_verified=False,metadata_count=None,source_queries=0,
        epoch_release_declaration_year=2016.0,epoch_verified_per_row=False,
        original_esa_numeric_parity_verified=False,candidate_identity_verified=False,
        source_rows_verified=0)
    return c

@contextmanager
def exact_cds():
    previous=g.ESA;g.ESA=CDS
    try:yield
    finally:g.ESA=previous

def tap(query,names,maxrec,deadline,c):
    raw=g.post(CDS,{"REQUEST":"doQuery","LANG":"ADQL","FORMAT":"votable","MAXREC":str(maxrec),"QUERY":query},
        ("application/x-votable+xml","text/xml","application/xml"),deadline,c)
    last=c["verified_response_receipts"][-1]
    g.need(last["provider"]=="ESA_DR3_TAP","LOCAL_FAIL");last["provider"]="CDS_TAPVIZIER"
    return g.votable(raw,names)

def chars(fields):
    g.need(all(f.get("datatype") in ("char","unicodeChar") for f in fields.values()),"TAP_DATATYPE")

def declaration(alias,datatype,unit):
    canonical=MAPPING[alias]
    if canonical=="duplicated_source":
        g.need(isinstance(datatype,str) and datatype.upper() in INT|{"BOOLEAN"} and (unit or "") in g.DIM,"TAP_DATATYPE")
    else:g.verify_decl(canonical,datatype,unit)

def conduct(c,deadline):
    with exact_cds():
        g.need(len(MAPPING)==30 and set(MAPPING.values())==set(g.SOURCE)-{"ref_epoch"},"LOCAL_FAIL")
        # Only the published table identifier; no wildcard matching or fallback.
        # Registry sometimes schema-qualifies a table, which this gate will
        # deliberately reject rather than infer an untested alias.
        rows,f=tap("SELECT table_name FROM TAP_SCHEMA.tables WHERE table_name='"+TABLE+"'",
            ("table_name",),2,deadline,c)
        chars(f)
        g.need(rows==[{"table_name":TABLE}],"TAP_SCHEMA")
        c["table_identity_verified"]=True
        pred=" FROM TAP_SCHEMA.columns WHERE table_name='"+TABLE+"' AND column_name IN ("+",".join("'"+k+"'" for k in MAPPING)+")"
        rows,f=tap("SELECT COUNT(*) AS candidate_count"+pred,("candidate_count",),2,deadline,c)
        g.verify_fields(f,{"candidate_count":"candidate_count"})
        g.need(len(rows)==1 and type(rows[0]["candidate_count"]) is int,"TAP_SCHEMA")
        c["metadata_count"]=rows[0]["candidate_count"]
        g.need(c["metadata_count"]==30,"TAP_SCHEMA")
        rows,f=tap("SELECT table_name,column_name,datatype,unit"+pred,
            ("table_name","column_name","datatype","unit"),31,deadline,c)
        chars(f);g.need(len(rows)==30,"TAP_SCHEMA")
        seen=set()
        for row in rows:
            alias=row["column_name"]
            g.need(row["table_name"]==TABLE and alias in MAPPING and alias not in seen,"TAP_SCHEMA")
            declaration(alias,row["datatype"],row["unit"]);seen.add(alias)
        g.need(seen==set(MAPPING),"TAP_SCHEMA")
        c["metadata_fields_verified"]=len(seen);c["schema_complete"]=True
        c["outcome"]="CDS_DOCUMENTED_SOURCE_SCHEMA_VERIFIED_NO_SOURCE_ROWS"

def source_result(rows,fields,verified_bridge):
    """Pure validator; a separate reviewed driver supplies original verified
    complete one-candidate bridge. This function performs no provider query."""
    aliases={k.lower():k for k in MAPPING}
    g.need(len(verified_bridge)==1 and len(rows)==1 and set(fields)==set(aliases),"SOURCE_INCOMPLETE")
    row=rows[0];g.need(set(row)==set(aliases),"SOURCE_INCOMPLETE")
    canonical={};specs={}
    for lower,alias in aliases.items():
        spec=fields[lower];declaration(alias,spec.get("datatype"),spec.get("unit"))
        name=MAPPING[alias];v=row[lower]
        if name=="duplicated_source":
            g.need(type(v) in (bool,int) and v in (0,1),"SOURCE_INCOMPLETE")
            v=bool(v);spec={"datatype":"boolean","unit":""}
        canonical[name]=v;specs[name]=spec
    # Fixed catalog-release declaration, NOT a per-source measured epoch.
    canonical["ref_epoch"]=2016.0;specs["ref_epoch"]={"datatype":"double","unit":"yr"}
    validated=g.source_result([canonical],specs,verified_bridge)
    return validated

def live_guard():
    before=g.BASE;g.BASE=BASE
    try:return g.live_guard()
    finally:g.BASE=before

def main():
    parser=argparse.ArgumentParser();parser.add_argument("--live",action="store_true",required=True);parser.parse_args()
    c=counters()
    try:
        live_guard()
        conduct(c,time.monotonic()+145)
    except g.Gate as e:c["outcome"]=e.code
    except Exception:c["outcome"]="LOCAL_FAIL"
    print(json.dumps(c,sort_keys=True,allow_nan=False))
    return 0 if c["schema_complete"] else 1
if __name__=="__main__":raise SystemExit(main())
