"""Reference-only offline adapter for authenticated MAST TIC request/response receipts.
No network, no observation reads, no protected partitions. All raw output stays local.
"""
import argparse
import hashlib
import pathlib
import re
import zipfile
import os
import tempfile
import json
from urllib.parse import urlparse
from collections import Counter

import cohort_gate as g

REQUIRED=("ID","version","GAIA","KIC","disposition","duplicate_id","ra","dec","POSflag",
          "pmRA","e_pmRA","pmDEC","e_pmDEC","PMflag","e_RA","e_Dec",
          "RA_orig","Dec_orig","e_RA_orig","e_Dec_orig")
STATIC=("ra","dec","POSflag","pmRA","e_pmRA","pmDEC","e_pmDEC","PMflag","e_RA","e_Dec",
        "RA_orig","Dec_orig","e_RA_orig","e_Dec_orig")
ROLE="REFERENCE"
SERVICE="Mast.Catalogs.Filtered.Tic"

def decimal(x,optional=False):
    if optional and x in (None,""):return None
    if isinstance(x,int) and not isinstance(x,bool):x=str(x)
    g.require(isinstance(x,str) and re.fullmatch(r"[1-9][0-9]*",x) is not None
              and len(x)<=19 and int(x)<=2**63-1,"TIC_PAGE_ID_INVALID")
    return x

def row_to_decl(row,response_sha,request_sha,receipt_sha,page,row_ordinal):
    for k in REQUIRED:g.require(k in row,"TIC_PAGE_REQUIRED_FIELD_MISSING")
    source={"ID":decimal(row["ID"]),"Version":row["version"],"GAIA":decimal(row["GAIA"],True),
        "KIC":decimal(row["KIC"],True),"dup_id":decimal(row["duplicate_id"],True),
        "disposition":row["disposition"]}
    # MAST TIC version is a per-entry date, not necessarily catalogue release.
    # tic_v82_aliases uses documented semantics; candidate Gaia DR2/KIC/duplicate links remain possible.
    mapped=g.tic_v82_aliases(source,response_sha)
    # Catalog positions (including original column variants) are retained but are
    # not an authenticated Gaia full-covariance/RV astrometric solution.
    metadata={k:row[k] for k in STATIC}
    for k,value in metadata.items():
        if k not in ("POSflag","PMflag") and value is not None:
            g.number(value)
    return {
        "token":"TIC:"+source["ID"],"partition":ROLE,
        "identity_status":mapped["identity_status"],"aliases":mapped["aliases"],
        "coverage":{k:"UNRESOLVED" for k in g.COVERAGE_KEYS},
        "astrometry":None,"apertures":[],
        "source_catalog_metadata":{"service":SERVICE,"catalog_release_declared":"TIC8.2",
            "entry_version":source["Version"],"disposition":source["disposition"],
            "nontrivial_tic_disposition":mapped["nontrivial_tic_disposition"],
            "response_sha256":response_sha,"request_sha256":request_sha,"receipt_sha256":receipt_sha,
            "page":page,"row_ordinal":row_ordinal,"canonical_row_sha256":g.sha(g.canonical(row)),
            "declared_catalog_coordinates_not_gaia_solution":metadata,"gaia_dr3_verified":False,
            "epic_field_available":False,"aperture_prf_membership_verified":False}}

def manifest_parse(raw):
    result={}
    for line in raw.decode("ascii").splitlines():
        # sha256sum format: exactly one digest and a relative member name.
        m=re.fullmatch(r"([0-9a-f]{64}) [ *](.+)",line)
        g.require(m is not None,"REFERENCE_MANIFEST_SYNTAX")
        key=m.group(2)
        if key.startswith("./"):key=key[2:]
        g.require(key not in result and not pathlib.PurePosixPath(key).is_absolute()
                  and ".." not in pathlib.PurePosixPath(key).parts,"REFERENCE_MANIFEST_PATH")
        result[key]=m.group(1)
    return result

def verify_page(request,response,receipt,page,expected_schema=None):
    g.require(request["service"]==SERVICE and request["format"]=="json"
              and request["pagesize"]==500 and request["page"]==1,"REFERENCE_REQUEST_SCOPE")
    params=request["params"]
    g.require(params["columns"]=="ID,version,GAIA,ra,dec,pmRA,pmDEC,contratio,disposition,Tmag","REFERENCE_COLUMNS_SCOPE")
    filters=params["filters"]
    g.require(isinstance(filters,list) and len(filters)==1 and filters[0]["paramName"]=="ID","REFERENCE_REQUEST_FILTER")
    requested=[decimal(x) for x in filters[0]["values"]]
    g.require(len(requested)==len(set(requested))==200,"REFERENCE_REQUEST_DUPLICATES_OR_PAGE_SIZE")
    g.require(receipt["role"]==ROLE and receipt["page"]==page and receipt["requested"]==len(requested)
              and receipt["http_exit"]==0 and receipt["status"]=="COMPLETE" and receipt["missing"]==[],
              "REFERENCE_RECEIPT_SCOPE")
    endpoint=urlparse(receipt["endpoint"])
    g.require(endpoint.scheme=="https" and endpoint.netloc=="mast.stsci.edu" and endpoint.path=="/api/v0/invoke"
              and not endpoint.query and not endpoint.fragment,"REFERENCE_RECEIPT_ENDPOINT")
    g.require(response["status"]=="COMPLETE" and response["paging"]=={"page":1,"pageSize":500,"pagesFiltered":1,
              "rows":len(requested),"rowsFiltered":len(requested),"rowsTotal":len(requested)},
              "REFERENCE_RESPONSE_NOT_COMPLETE")
    fields=response["fields"];names=[v["name"] for v in fields]
    g.require(len(names)==125 and len(set(names))==125 and set(REQUIRED)<=set(names)
              and "EPIC" not in names,"REFERENCE_SCHEMA_MISMATCH")
    types={v["name"]:v["type"] for v in fields}
    expected_types={"ID":"string","version":"string","GAIA":"string","KIC":"int","disposition":"string",
        "duplicate_id":"string",**{k:"float" for k in STATIC if k not in ("POSflag","PMflag")}}
    g.require(all(types.get(k)==v for k,v in expected_types.items()),"REFERENCE_FIELD_TYPE_MISMATCH")
    signature=g.sha(g.canonical(fields))
    g.require(expected_schema is None or signature==expected_schema,"REFERENCE_SCHEMA_DRIFT")
    rows=response["data"]
    g.require(isinstance(rows,list) and all(isinstance(row,dict) and set(row)==set(names) for row in rows),
              "REFERENCE_ROW_SCHEMA_MISMATCH")
    ids=[decimal(row["ID"]) for row in rows]
    g.require(len(ids)==len(set(ids)) and set(ids)==set(requested)
              and receipt["rows"]==len(ids) and receipt["unique"]==len(ids),"REFERENCE_REQUEST_RESPONSE_ID_MISMATCH")
    return rows,ids,signature

def adapt(archive,expected_archive_sha,output,expected_pages=50,expected_count=10000):
    """Authenticated exact reference archive only, no archive extraction.
    Output is created atomically, no replacement of previous evidence.
    """
    g.exact_sha(expected_archive_sha)
    path=pathlib.Path(archive);dest=pathlib.Path(output)
    g.require(path.is_file() and not path.is_symlink() and not dest.exists() and not dest.is_symlink(),"LOCAL_FILE_SCOPE")
    fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW)
    with os.fdopen(fd,"rb") as stream:
        g.require(g.hash_stream(stream)==expected_archive_sha,"REFERENCE_ARCHIVE_SHA_MISMATCH")
        with zipfile.ZipFile(stream) as z:
            names=z.namelist()
            base=[f"processing/catalog/REFERENCE-{i:03d}" for i in range(expected_pages)]
            expected={b+suffix for b in base for suffix in (".json",".request.json",".receipt.json")}
            g.require(len(names)==len(set(names)) and set(names)==expected|{"SHA256SUMS.txt"},"REFERENCE_ARCHIVE_MEMBER_SCOPE")
            manifest=manifest_parse(z.read("SHA256SUMS.txt"))
            g.require(set(manifest)==expected,"REFERENCE_MANIFEST_MEMBER_SCOPE")
            schema=None;seen=set();gaia=set();counts=Counter();digest=hashlib.sha256()
            tmp=None
            try:
                with tempfile.NamedTemporaryFile(mode="wb",dir=dest.parent,prefix=".source-decls-",delete=False) as out:
                    tmp=pathlib.Path(out.name)
                    for i,b in enumerate(base):
                        raw=[z.read(b+suffix) for suffix in (".json",".request.json",".receipt.json")]
                        shas=[g.sha(x) for x in raw]
                        for suffix,h in zip((".json",".request.json",".receipt.json"),shas):
                            g.require(manifest[b+suffix]==h,"REFERENCE_MEMBER_SHA_MISMATCH")
                        response,request,receipt=map(g.unique_json,raw)
                        g.require(receipt["sha256"]==shas[0],"REFERENCE_RECEIPT_RESPONSE_SHA_MISMATCH")
                        rows,ids,schema=verify_page(request,response,receipt,i,schema)
                        g.require(not (seen & set(ids)),"REFERENCE_DUPLICATE_ACROSS_PAGES");seen.update(ids)
                        for j,row in enumerate(rows):
                            decl=row_to_decl(row,*shas,i,j)
                            aliases=decl["aliases"]
                            for a in aliases:
                                if a["namespace"]=="GAIA" and a["release"]=="DR2":gaia.add(a["identifier"]);counts["gaia_dr2_present"]+=1
                                if a["namespace"]=="TIC" and a["relation"]=="POSSIBLE":counts["duplicate_id_present"]+=1
                                if a["namespace"]=="KIC":counts["kic_present"]+=1
                            counts["coordinate_pair_present"]+=row["ra"] is not None and row["dec"] is not None
                            counts["proper_motion_pair_present"]+=row["pmRA"] is not None and row["pmDEC"] is not None
                            line=g.canonical(decl)+b"\n";out.write(line);digest.update(line)
                    g.require(len(seen)==expected_count and g.hash_stream(stream)==expected_archive_sha,"REFERENCE_COUNT_OR_ARCHIVE_CHANGED")
                    out.flush();os.fsync(out.fileno())
                # Atomic no-replacement publication on same directory/fs.
                os.link(tmp,dest);tmp.unlink();tmp=None
                return {"reference_only":True,"archive_sha256":expected_archive_sha,"pages":expected_pages,
                    "targets":len(seen),"schema_sha256":schema,"derived_ndjson_sha256":digest.hexdigest(),
                    "gaia_dr2_distinct":len(gaia),"metadata_counts":dict(counts),
                    "gaia_dr3_verified_count":0,"full_covariance_verified_count":0,
                    "aperture_prf_membership_verified_count":0,"scientific_independence_proven":False}
            finally:
                if tmp is not None:tmp.unlink(missing_ok=True)

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("archive");p.add_argument("archive_sha256");p.add_argument("output")
    a=p.parse_args()
    try:print(json.dumps(adapt(a.archive,a.archive_sha256,a.output),sort_keys=True))
    except Exception:print("REFERENCE_TIC_ADAPTER_UNAVAILABLE");raise SystemExit(1)
