"""Private research overlay for verified receipt geometry and DR3 bridge metadata.
Reuses the exact accepted cohort_gate Graph; original completed index is read-only.
No provider access, original FITS/cadence-mask claim, or statistical calibration.
"""
import argparse
import csv
import hashlib
import io
import json
import math
import os
import pathlib
import re
import sqlite3
import tempfile
from collections import Counter

import cohort_gate as g

SCOPE="SINTESYS_RECEIPT_ONLY_GEOMETRY_AND_DR3_BRIDGE_V1"
NATIVE="VERIFIED_NATIVE_120S_FOR_STANDARD_REPLAY"
HULL="STORED_SPACECRAFT_TJD_TIME_MINUS_TIMECORR_BTJD_REFERENCE_2457000"
PAIR_FIELDS=("sector","camera","ccd","tic1","tic2","shared_optimal_pixels","spacecraft_time_hulls_overlap")
BRIDGE_FIELDS={"dr2_source_id","dr3_source_id","angular_distance","magnitude_difference",
    "proper_motion_propagation","best_class_name","best_class_score"}
DDL="""
CREATE TABLE receipt_geometry(id INTEGER PRIMARY KEY,target INTEGER NOT NULL,side TEXT NOT NULL,sector INTEGER NOT NULL,
 camera INTEGER,ccd INTEGER,status TEXT NOT NULL,product_sha TEXT,receipt_page_sha TEXT NOT NULL,
 audit_table_sha TEXT NOT NULL,receipt_row_sha TEXT NOT NULL,audit_row_sha TEXT NOT NULL,
 hull_start REAL,hull_end REAL,pixel_count INTEGER NOT NULL,UNIQUE(target,side));
CREATE UNIQUE INDEX receipt_admitted_product ON receipt_geometry(product_sha) WHERE status='ADMITTED_RECEIPT_ONLY';
CREATE INDEX receipt_geometry_scope ON receipt_geometry(target,sector,camera,ccd);
CREATE TABLE receipt_pixel(product INTEGER,rawx INTEGER,rawy INTEGER,PRIMARY KEY(product,rawx,rawy));
CREATE TABLE receipt_pair(product_a INTEGER,product_b INTEGER,shared_pixels INTEGER,hulls_overlap INTEGER,
 PRIMARY KEY(product_a,product_b));
CREATE TABLE bridge_page(page INTEGER PRIMARY KEY,receipt_sha TEXT,csv_sha TEXT,raw_sha TEXT,
 provenance TEXT,requested INTEGER,returned INTEGER,unique_dr2 INTEGER);
CREATE TABLE bridge_request(dr2 TEXT PRIMARY KEY,page INTEGER);
CREATE TABLE bridge_pair(dr2 TEXT,dr3 TEXT,page INTEGER,row_sha TEXT,PRIMARY KEY(dr2,dr3));
"""

def dec(x):
    if isinstance(x,int) and not isinstance(x,bool):x=str(x)
    g.require(isinstance(x,str) and re.fullmatch(r"[1-9][0-9]*",x) and len(x)<=19 and int(x)<=2**63-1,
              "EXACT_IDENTIFIER_INVALID")
    return x

def ji(x):
    g.require(isinstance(x,int) and not isinstance(x,bool),"RECEIPT_INTEGER_INVALID")
    return x

def ti(x):
    # TSV nonnegative integer cells; no float or bool coercion.
    g.require(isinstance(x,str) and re.fullmatch(r"0|[1-9][0-9]*",x),"AUDIT_INTEGER_INVALID")
    return int(x)

def real(x):
    return g.number(x)

def tr(x):
    g.require(isinstance(x,str) and bool(x),"AUDIT_REAL_INVALID")
    return real(float(x))

def boolean_text(x):
    g.require(x in ("True","False","true","false","1","0"),"BOOL_CELL_UNKNOWN")
    return x in ("True","true","1")

def open_exact(path,expected):
    g.exact_sha(expected)
    p=pathlib.Path(path)
    g.require(p.is_file() and not p.is_symlink(),"INPUT_NOT_REGULAR")
    f=os.fdopen(os.open(p,os.O_RDONLY|os.O_NOFOLLOW),"rb")
    try:g.require(g.hash_stream(f)==expected,"INPUT_SHA_MISMATCH")
    except BaseException:f.close();raise
    return f

def read_ndjson(path,expected):
    with open_exact(path,expected) as f:
        h=hashlib.sha256()
        for line in f:
            h.update(line)
            yield g.unique_json(line)
        g.require(h.hexdigest()==expected and g.hash_stream(f)==expected,"INPUT_CHANGED")

def read_pairs(path,expected):
    with open_exact(path,expected) as f:
        raw=f.read()
        g.require(g.sha(raw)==expected and g.hash_stream(f)==expected,"PAIR_TABLE_CHANGED")
    return csv.DictReader(io.StringIO(raw.decode("utf-8")),delimiter="\t")

class Overlay(g.Graph):
    """Only instantiated on a private verified COPY of the original graph."""
    def graph_digest(self):
        h=hashlib.sha256()
        h.update((SCOPE+"\n"+super().graph_digest()+"\n").encode())
        for table,order in (("receipt_geometry","id"),("receipt_pixel","product,rawx,rawy"),
                            ("receipt_pair","product_a,product_b"),("bridge_page","page"),
                            ("bridge_request","dr2"),("bridge_pair","dr2,dr3")):
            h.update(table.encode()+b"\x00")
            for row in self.db.execute(f"SELECT * FROM {table} ORDER BY {order}"):
                raw=g.canonical(list(row));h.update(len(raw).to_bytes(8,"big"));h.update(raw)
        h.update(self.meta("base_graph_sha").encode())
        h.update(self.meta("overlay_protocol_sha").encode())
        return h.hexdigest()
    def target(self,tic):
        token="TIC:"+dec(tic)
        r=self.db.execute("SELECT id,partition_name FROM target WHERE token=?",(token,)).fetchone()
        g.require(r is not None and r[1]=="REFERENCE","TARGET_OUTSIDE_REFERENCE_SCOPE")
        return r[0]
    def ingest_geometry(self,wrapper,audit_table_sha):
        a,b=wrapper["acquisition"],wrapper["audit"]
        page_sha=g.exact_sha(wrapper["acquisition_page_sha256"])
        g.require(g.exact_sha(wrapper["audit_table_sha256"])==audit_table_sha,"AUDIT_TABLE_SCOPE")
        g.require(b["acquisition_receipt_sha256"]==page_sha,"ACQUISITION_RECEIPT_IDENTITY")
        t=self.target(a["tic"])
        side=a["side"]
        sec=ji(a["sector"])
        g.require(side in ("A","B") and sec>0 and dec(a["tic"])==dec(b["tic"]) and side==b["side"]
                  and sec==ti(b["sector"]) and a["filename"]==b["filename"]
                  and a["index_sha256"]==b["index_sha256"] and a["status"]==b["transfer_status"],
                  "RECEIPT_AUDIT_PRODUCT_IDENTITY")
        g.exact_sha(a["index_sha256"])
        ash=g.sha(g.canonical(a));bsh=g.sha(g.canonical(b))
        admitted=a.get("native_status")==NATIVE
        if not admitted:
            g.require(a.get("native_status")=="UNAVAILABLE_OR_INVALID" and a.get("sha256") is None
                      and a.get("bytes") is None and b["admitted_sha256"] in ("",None)
                      and b["sha_status"]=="UNADMITTED_TRANSFER_BYTES_RECEIPT","UNADMITTED_PRODUCT_CLAIM")
            attempted=g.exact_sha(b["unadmitted_attempt_sha256"])
            g.require(isinstance(a.get("attempts"),list) and any(x.get("sha256")==attempted for x in a["attempts"]),
                      "UNADMITTED_ATTEMPT_RECEIPT_MISMATCH")
            self.db.execute("""INSERT INTO receipt_geometry(target,side,sector,status,receipt_page_sha,
                audit_table_sha,receipt_row_sha,audit_row_sha,pixel_count) VALUES(?,?,?,?,?,?,?,?,0)""",
                (t,side,sec,"UNADMITTED_RECEIPT_ONLY",page_sha,audit_table_sha,ash,bsh))
            return False
        product=g.exact_sha(a["sha256"])
        g.require(a["status"]=="TRANSFERRED_VERIFIED" and b["sha_status"]=="ADMITTED_ORIGINAL_RECEIPT"
                  and product==b["admitted_sha256"]
                  and ji(a["bytes"])==ti(b["bytes"]) and ji(a["raw_rows"])==ti(b["raw_rows"])
                  and ji(a["valid_native_rows"])==ti(b["valid_native_rows"])
                  and 0<ji(a["valid_native_rows"])<=ji(a["raw_rows"]) and a["checksum"]==["PRIMARY","LIGHTCURVE","APERTURE"],
                  "ADMITTED_PRODUCT_AUDIT_MISMATCH")
        cam,ccd=ji(a["camera"]),ji(a["ccd"])
        g.require(1<=cam<=4 and 1<=ccd<=4 and cam==ti(b["camera"]) and ccd==ti(b["ccd"]),
                  "RECEIPT_DETECTOR_SCOPE")
        lo,hi=real(a["first_spacecraft_TJD"]),real(a["last_spacecraft_TJD"])
        g.require(lo<=hi,"RECEIPT_HULL_INVALID")
        pixels=a["optimal_pixels"]
        g.require(isinstance(pixels,list) and pixels,"OPTIMAL_PIXEL_LIST_UNAVAILABLE")
        seen=set()
        for xy in pixels:
            g.require(isinstance(xy,list) and len(xy)==2,"RAW_PIXEL_PAIR_INVALID")
            x,y=map(ji,xy)
            g.require(x>=0 and y>=0 and (x,y) not in seen,"RAW_PIXEL_DUPLICATE_OR_INVALID")
            seen.add((x,y)) # PHYSICAL WCS RAWX column, RAWY row, not swapped
        g.require(len(seen)==ti(b["optimal_aperture_pixels"]) and len(seen)<=ji(a["aperture_pixels"]),
                  "OPTIMAL_PIXEL_COUNT_MISMATCH")
        pid=self.db.execute("""INSERT INTO receipt_geometry(target,side,sector,camera,ccd,status,product_sha,
            receipt_page_sha,audit_table_sha,receipt_row_sha,audit_row_sha,hull_start,hull_end,pixel_count)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
            (t,side,sec,cam,ccd,"ADMITTED_RECEIPT_ONLY",product,page_sha,audit_table_sha,ash,bsh,lo,hi,len(seen))).lastrowid
        self.db.executemany("INSERT INTO receipt_pixel VALUES(?,?,?)",((pid,x,y) for x,y in sorted(seen)))
        return True
    def resolve_product(self,t,sec,cam,ccd):
        rows=self.db.execute("""SELECT id,hull_start,hull_end FROM receipt_geometry
            WHERE target=? AND sector=? AND camera=? AND ccd=? AND status='ADMITTED_RECEIPT_ONLY'""",(t,sec,cam,ccd)).fetchall()
        g.require(len(rows)==1,"PAIR_RECEIPT_PRODUCT_AMBIGUOUS_OR_MISSING")
        return rows[0]
    def ingest_pair(self,row):
        g.require(set(row)==set(PAIR_FIELDS),"PAIR_TABLE_SCHEMA")
        t,u=self.target(row["tic1"]),self.target(row["tic2"])
        g.require(t!=u,"PAIR_SELF_TARGET")
        sec,cam,ccd=map(ti,(row["sector"],row["camera"],row["ccd"]))
        a,al,ah=self.resolve_product(t,sec,cam,ccd)
        b,bl,bh=self.resolve_product(u,sec,cam,ccd)
        actual=self.db.execute("""SELECT count(*) FROM receipt_pixel a JOIN receipt_pixel b
            ON a.rawx=b.rawx AND a.rawy=b.rawy WHERE a.product=? AND b.product=?""",(a,b)).fetchone()[0]
        overlap=al<=bh and bl<=ah
        g.require(actual==ti(row["shared_optimal_pixels"]) and actual>0
                  and overlap==boolean_text(row["spacecraft_time_hulls_overlap"]),"PAIR_RECEIPT_RELATION_MISMATCH")
        self.db.execute("INSERT INTO receipt_pair VALUES(?,?,?,?)",(*sorted((a,b)),actual,int(overlap)))
        self.link(t,u,"RECEIPT_SHARED_PIXEL_WITH_HULL_OVERLAP" if overlap else "RECEIPT_SHARED_PIXEL_DISJOINT_HULL")
    def ingest_bridge_page(self,wrapper):
        receipt=wrapper["receipt"];page=ji(receipt["page"])
        g.require(set(wrapper)=={"receipt","candidate_rows","raw_provider_votable_sha256","csv_sha256","receipt_sha256","raw_pairs_verified"},"GAIA_WRAPPER_SCHEMA")
        g.require(receipt["role"]=="REFERENCE" and receipt["http_exit"]==0 and receipt["status"]=="COMPLETE"
                  and receipt["query_status"]==["OK"] and receipt["endpoint"]=="https://gea.esac.esa.int/tap-server/tap/sync",
                  "GAIA_RECEIPT_SCOPE")
        rec_sha=g.exact_sha(wrapper["receipt_sha256"])
        csv_sha=g.exact_sha(wrapper["csv_sha256"])
        g.require(csv_sha==receipt["csv_sha256"],"GAIA_CSV_RECEIPT_SHA")
        g.exact_sha(receipt["sha256"]) # declared digest, raw absence remains unknown
        raw=wrapper["raw_provider_votable_sha256"]
        if raw is not None:
            g.require(g.exact_sha(raw)==receipt["sha256"] and wrapper["raw_pairs_verified"] is True,"GAIA_RAW_RECEIPT_SHA")
            prov="RAW_PROVIDER_VOTABLE_VERIFIED"
            evidence=raw
        else:
            g.require(wrapper["raw_pairs_verified"] is False,"GAIA_RAW_UNKNOWN")
            prov="CSV_ONLY_RECEIPT_VERIFIED"
            evidence=csv_sha
        # Exact archived ADQL suffix, not a separately supplied ID list.
        q=receipt["query"]
        m=re.search(r"\bWHERE\s+n\.dr2_source_id\s+IN\s*\(([\d,\s]+)\)\s*$",q,re.IGNORECASE)
        g.require(m is not None,"GAIA_QUERY_REQUEST_IDENTITY")
        ids=[dec(x.strip()) for x in m.group(1).split(",")]
        g.require(ids and len(ids)==len(set(ids))==ji(receipt["requested"]),"GAIA_REQUEST_IDS")
        for d in ids:
            g.require(self.db.execute("SELECT 1 FROM alias WHERE ns='GAIA' AND release='DR2' AND ident=? LIMIT 1",(d,)).fetchone() is not None,
                      "GAIA_REQUEST_NOT_REFERENCE_DR2")
            self.db.execute("INSERT INTO bridge_request VALUES(?,?)",(d,page))
        rows=wrapper["candidate_rows"];seen=set();returned=set()
        g.require(isinstance(rows,list) and len(rows)==ji(receipt["rows"]),"GAIA_CSV_ROW_COUNT")
        for row in rows:
            g.require(set(row)==BRIDGE_FIELDS,"GAIA_CSV_SCHEMA")
            d,r=dec(row["dr2_source_id"]),dec(row["dr3_source_id"])
            g.require(d in ids and (d,r) not in seen,"GAIA_CANDIDATE_SCOPE_OR_DUPLICATE")
            seen.add((d,r));returned.add(d)
            # Nullable ancillary values retained in the source row hash;
            # never select by proximity/score or imply source exclusivity.
            if row["angular_distance"] not in (None,""):g.require(tr(row["angular_distance"])>=0,"GAIA_DISTANCE_INVALID")
            if row["magnitude_difference"] not in (None,""):tr(row["magnitude_difference"])
            if row["proper_motion_propagation"] not in (None,""):boolean_text(row["proper_motion_propagation"])
            self.db.execute("INSERT INTO bridge_pair VALUES(?,?,?,?)",(d,r,page,g.sha(g.canonical(row))))
            for (target,) in self.db.execute("SELECT DISTINCT target FROM alias WHERE ns='GAIA' AND release='DR2' AND ident=?",(d,)):
                self.put_alias(target,g.alias_decl("GAIA","DR3",r,"POSSIBLE",evidence),"POSSIBLE")
        g.require(len(returned)==ji(receipt["unique_dr2"]),"GAIA_UNIQUE_DR2_COUNT")
        self.db.execute("INSERT INTO bridge_page VALUES(?,?,?,?,?,?,?,?)",
            (page,rec_sha,csv_sha,raw,prov,len(ids),len(rows),len(returned)))
    def overlay_summary(self):
        out=super().summary()
        q=self.db.execute
        out.update({"overlay_scope":SCOPE,"base_graph_sha256":self.meta("base_graph_sha"),
            "geometry_receipts":q("SELECT count(*) FROM receipt_geometry").fetchone()[0],
            "geometry_admitted_hosts":q("SELECT count(DISTINCT target) FROM receipt_geometry WHERE status='ADMITTED_RECEIPT_ONLY'").fetchone()[0],
            "admitted_geometry_receipts":q("SELECT count(*) FROM receipt_geometry WHERE status='ADMITTED_RECEIPT_ONLY'").fetchone()[0],
            "ordered_raw_pixel_entries":q("SELECT count(*) FROM receipt_pixel").fetchone()[0],
            "validated_prior_pair_rows":q("SELECT count(*) FROM receipt_pair").fetchone()[0],
            "validated_prior_pairs_overlapping_hulls":q("SELECT count(*) FROM receipt_pair WHERE hulls_overlap=1").fetchone()[0],
            "validated_prior_host_pairs":q("""SELECT count(*) FROM (SELECT min(a.target,b.target),max(a.target,b.target)
              FROM receipt_pair p JOIN receipt_geometry a ON a.id=p.product_a JOIN receipt_geometry b ON b.id=p.product_b
              GROUP BY min(a.target,b.target),max(a.target,b.target))""").fetchone()[0],
            "raw_provider_bridge_pages":q("SELECT count(*) FROM bridge_page WHERE provenance='RAW_PROVIDER_VOTABLE_VERIFIED'").fetchone()[0],
            "csv_only_bridge_pages":q("SELECT count(*) FROM bridge_page WHERE provenance='CSV_ONLY_RECEIPT_VERIFIED'").fetchone()[0],
            "bridge_requested_dr2":q("SELECT count(*) FROM bridge_request").fetchone()[0],
            "bridge_candidate_pairs":q("SELECT count(*) FROM bridge_pair").fetchone()[0],
            "raw_provider_bridge_candidate_pairs":q("SELECT count(*) FROM bridge_pair p JOIN bridge_page b ON b.page=p.page WHERE b.provenance='RAW_PROVIDER_VOTABLE_VERIFIED'").fetchone()[0],
            "csv_only_bridge_candidate_pairs":q("SELECT count(*) FROM bridge_pair p JOIN bridge_page b ON b.page=p.page WHERE b.provenance='CSV_ONLY_RECEIPT_VERIFIED'").fetchone()[0],
            "receipt_pair_enumeration_independently_recomputed":False,
            "original_fits_mask_wcs_prf_verified_by_overlay":False,"exact_cadence_overlap_proven":False,
            "bridge_source_exclusivity_proven":False,"full_astrometric_covariance_verified_by_overlay":False,
            "statistical_independence_proven":False,"certified_null_controls":None,"calibration_eligible_count":None,
            "fap":None,"fpp":None,"nfpp":None})
        return out

def readonly_graph(path):
    p=pathlib.Path(path).absolute()
    g.require(p.is_file() and not p.is_symlink(),"BASE_NOT_REGULAR")
    db=sqlite3.connect(p.as_uri()+"?mode=ro",uri=True)
    db.execute("PRAGMA query_only=ON")
    graph=g.Graph.__new__(g.Graph);graph.db=db
    return graph

def build_overlay(base_path,geometry_path,pairs_path,bridge_path,protocol,destination):
    g.require(protocol["scope"]==SCOPE and protocol["hull_model"]==HULL,"OVERLAY_SCOPE")
    for k in ("base_graph_sha256","geometry_sha256","pair_table_sha256","bridge_sha256","audit_table_sha256"):
        g.exact_sha(protocol[k])
    dest=pathlib.Path(destination)
    g.require(not dest.exists() and not dest.is_symlink(),"DESTINATION_ALREADY_EXISTS")
    base=readonly_graph(base_path)
    tmp=None;overlay=None
    try:
        # Exact accepted original digest; this method is read-only.
        before=base.summary()
        g.require(before["graph_sha256"]==protocol["base_graph_sha256"],"BASE_GRAPH_DIGEST_MISMATCH")
        parts=dict(base.db.execute("SELECT partition_name,count(*) FROM target GROUP BY partition_name"))
        g.require(parts=={"REFERENCE":ji(protocol["expected_targets"])},"BASE_NOT_REFERENCE_ONLY")
        fd,temp=tempfile.mkstemp(prefix=".receipt-overlay-",dir=dest.parent);os.close(fd);tmp=pathlib.Path(temp)
        copied=sqlite3.connect(tmp)
        try:base.db.backup(copied)
        finally:copied.close()
        g.require(base.summary()==before,"BASE_GRAPH_CHANGED")
        original_copy=readonly_graph(tmp)
        try:g.require(original_copy.summary()==before,"BASE_COPY_DIGEST_MISMATCH")
        finally:original_copy.close()
        overlay=Overlay(tmp)
        overlay.db.executescript(DDL)
        with overlay.db:
            overlay.put("base_graph_sha",before["graph_sha256"])
            overlay.put("overlay_protocol_sha",g.sha(g.canonical(protocol)))
            overlay.put("complete",0)
            for wrapper in read_ndjson(geometry_path,protocol["geometry_sha256"]):
                overlay.ingest_geometry(wrapper,protocol["audit_table_sha256"])
            q=overlay.db.execute
            g.require(q("SELECT count(*) FROM receipt_geometry").fetchone()[0]==ji(protocol["expected_receipt_rows"])
                      and q("SELECT count(*) FROM receipt_geometry WHERE status='ADMITTED_RECEIPT_ONLY'").fetchone()[0]==ji(protocol["expected_admitted_rows"])
                      and q("SELECT count(*) FROM receipt_pixel").fetchone()[0]==ji(protocol["expected_pixel_entries"])
                      and q("SELECT count(*) FROM (SELECT target FROM receipt_geometry GROUP BY target HAVING count(*)=2)").fetchone()[0]==parts["REFERENCE"],
                      "GEOMETRY_ROSTER_INCOMPLETE")
            pairs=read_pairs(pairs_path,protocol["pair_table_sha256"])
            g.require(tuple(pairs.fieldnames or ())==PAIR_FIELDS,"PAIR_TABLE_SCHEMA")
            for row in pairs:overlay.ingest_pair(row)
            g.require(q("SELECT count(*) FROM receipt_pair").fetchone()[0]==ji(protocol["expected_pair_rows"]),"PAIR_TABLE_COUNT")
            for wrapper in read_ndjson(bridge_path,protocol["bridge_sha256"]):overlay.ingest_bridge_page(wrapper)
            g.require(q("SELECT count(*) FROM bridge_page").fetchone()[0]==ji(protocol["expected_bridge_pages"])
                      and q("SELECT count(*) FROM bridge_pair").fetchone()[0]==ji(protocol["expected_bridge_pairs"])
                      and q("SELECT count(*) FROM (SELECT DISTINCT ident FROM alias WHERE ns='GAIA' AND release='DR2' EXCEPT SELECT dr2 FROM bridge_request)").fetchone()[0]==0,
                      "GAIA_BRIDGE_ROSTER_INCOMPLETE")
            # Explicitly label the receipt-only scope; never launder it into
            # DECLARED_COMPLETE aperture/membership or independent controls.
            for t,raw in q("SELECT id,unresolved FROM target ORDER BY id"):
                unresolved=set(json.loads(raw))
                unresolved.add("RECEIPT_ONLY_NOT_FULL_MASK_WCS_PRF_EVIDENCE")
                overlay.db.execute("UPDATE target SET unresolved=? WHERE id=?",(json.dumps(sorted(unresolved)),t))
            overlay.db.execute("DELETE FROM component_summary")
            overlay.finalize({"partition_counts":parts})
        result=overlay.overlay_summary()
        overlay.db.execute("PRAGMA wal_checkpoint(TRUNCATE)")
        overlay.db.execute("PRAGMA journal_mode=DELETE")
        overlay.close();overlay=None
        reopened=Overlay.__new__(Overlay)
        reopened.db=sqlite3.connect(tmp.absolute().as_uri()+"?mode=ro",uri=True)
        try:g.require(reopened.overlay_summary()==result,"OVERLAY_REOPEN_MISMATCH")
        finally:reopened.close()
        with open(tmp,"rb") as f:os.fsync(f.fileno())
        os.link(tmp,dest);tmp.unlink();tmp=None
        return result
    finally:
        if overlay is not None:overlay.close()
        base.close()
        if tmp is not None:tmp.unlink(missing_ok=True)

if __name__=="__main__":
    p=argparse.ArgumentParser()
    for field in ("base","geometry","pairs","bridge","protocol","destination"):p.add_argument(field)
    a=p.parse_args()
    try:
        with open(a.protocol,"rb") as f:protocol=g.unique_json(f.read())
        print(json.dumps(build_overlay(a.base,a.geometry,a.pairs,a.bridge,protocol,a.destination),sort_keys=True))
    except Exception:print("RECEIPT_OVERLAY_UNAVAILABLE");raise SystemExit(1)
