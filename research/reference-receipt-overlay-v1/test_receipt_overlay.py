import copy
import csv
import hashlib
import pathlib
import tempfile
import unittest

import cohort_gate as g
import receipt_overlay as o

H="a"*64;A="b"*64;C="c"*64;R="d"*64
def dig(s):return hashlib.sha256(s.encode()).hexdigest()

def geometry(t,side,sector,x,y,lo,hi,cam=1,ccd=1,admitted=True):
    sha=dig(str(t)+side)
    a={"tic":str(t),"side":side,"sector":sector,"filename":str(t)+side+".fits","index_sha256":H,
       "status":"TRANSFERRED_VERIFIED" if admitted else "UNAVAILABLE_OR_INVALID",
       "native_status":o.NATIVE if admitted else "UNAVAILABLE_OR_INVALID","sha256":sha if admitted else None,
       "bytes":4096 if admitted else None,
       "attempts":[{"sha256":C}]}
    b={"tic":str(t),"side":side,"sector":str(sector),"filename":a["filename"],"index_sha256":H,
       "acquisition_receipt_sha256":R,"transfer_status":a["status"],
       "sha_status":"ADMITTED_ORIGINAL_RECEIPT" if admitted else "UNADMITTED_TRANSFER_BYTES_RECEIPT",
       "admitted_sha256":sha if admitted else "","unadmitted_attempt_sha256":"" if admitted else C,
       "bytes":"4096" if admitted else ""}
    if admitted:
        a.update(raw_rows=20,valid_native_rows=18,checksum=["PRIMARY","LIGHTCURVE","APERTURE"],
            camera=cam,ccd=ccd,first_spacecraft_TJD=lo,last_spacecraft_TJD=hi,optimal_pixels=[[x,y]],aperture_pixels=4)
        b.update(raw_rows="20",valid_native_rows="18",camera=str(cam),ccd=str(ccd),optimal_aperture_pixels="1")
    return {"acquisition":a,"audit":b,"acquisition_page_sha256":R,"audit_table_sha256":A}

def bridge(page,ids,pairs,raw=True):
    rawsha=dig("raw"+str(page));csvsha=dig("csv"+str(page))
    rows=[{"dr2_source_id":str(d),"dr3_source_id":str(r),"angular_distance":"0.05","magnitude_difference":"",
           "proper_motion_propagation":"True","best_class_name":"","best_class_score":""} for d,r in pairs]
    rec={"role":"REFERENCE","page":page,"requested":len(ids),"http_exit":0,"status":"COMPLETE","query_status":["OK"],
         "rows":len(rows),"unique_dr2":len(set(d for d,_ in pairs)),
         "query":"SELECT dr2_source_id,dr3_source_id FROM gaiadr3.dr2_neighbourhood AS n WHERE n.dr2_source_id IN ("+
             ",".join(map(str,ids))+")","csv_sha256":csvsha,"sha256":rawsha,
         "endpoint":"https://gea.esac.esa.int/tap-server/tap/sync"}
    return {"receipt":rec,"receipt_sha256":dig("receipt"+str(page)),"csv_sha256":csvsha,
            "raw_provider_votable_sha256":rawsha if raw else None,"raw_pairs_verified":raw,
            "candidate_rows":rows}

def fixture(dir):
    d=pathlib.Path(dir);base=d/"base.sqlite";src=d/"base.ndjson"
    originals=[{"token":"TIC:"+str(t),"partition":"REFERENCE",
              "aliases":[g.alias_decl("TIC","8.2",str(t),"IDENTITY",H),
                         g.alias_decl("GAIA","DR2",str(t+100),"POSSIBLE",H)],
              "coverage":{},"identity_status":"UNRESOLVED_SOURCE_RELATION","astrometry":None,"apertures":[]}
              for t in (1,2,3)]
    def ndjson(p,rows):
        p.write_bytes(b"".join(g.canonical(row)+b"\n" for row in rows));return g.sha(p.read_bytes())
    original_sha=ndjson(src,originals)
    orig=g.run_index(base,src,{"schema":g.SCHEMA,"input_sha256":original_sha,"protocol_evidence_sha256":H,
        "comparison_epoch_tcb":2016.,"sigma_multiplier":3.,"systematic_margin_mas":0.,"partition_counts":{"REFERENCE":3}})
    geom=[geometry(1,"A",1,5,7,10.,20.),geometry(1,"B",2,6,9,30.,40.),
          geometry(2,"A",1,5,7,15.,25.),geometry(2,"B",2,9,6,30.,40.),
          geometry(3,"A",1,5,7,10.,20.,admitted=False),geometry(3,"B",2,6,9,50.,60.)]
    pairs=[{"sector":"1","camera":"1","ccd":"1","tic1":"1","tic2":"2","shared_optimal_pixels":"1",
            "spacecraft_time_hulls_overlap":"True"},
           {"sector":"2","camera":"1","ccd":"1","tic1":"1","tic2":"3","shared_optimal_pixels":"1",
            "spacecraft_time_hulls_overlap":"False"}]
    bridges=[bridge(0,[101,102],[(101,201),(102,201)],True),bridge(1,[103],[(103,203),(103,204)],False)]
    paths=(d/"geometry.ndjson",d/"pairs.tsv",d/"bridge.ndjson")
    def write():
        gs=ndjson(paths[0],geom)
        with open(paths[1],"w",newline="") as f:
            w=csv.DictWriter(f,fieldnames=o.PAIR_FIELDS,delimiter="\t");w.writeheader();w.writerows(pairs)
        bs=ndjson(paths[2],bridges)
        return {"scope":o.SCOPE,"hull_model":o.HULL,"base_graph_sha256":orig["graph_sha256"],
            "geometry_sha256":gs,"pair_table_sha256":g.sha(paths[1].read_bytes()),"bridge_sha256":bs,
            "audit_table_sha256":A,"expected_targets":3,"expected_receipt_rows":6,"expected_admitted_rows":5,
            "expected_pixel_entries":5,"expected_pair_rows":len(pairs),"expected_bridge_pages":2,"expected_bridge_pairs":4}
    return base,paths,geom,pairs,bridges,write

class OverlayTest(unittest.TestCase):
    def exercise(self,fn):
        with tempfile.TemporaryDirectory() as d:
            base,paths,geom,pairs,bridges,write=fixture(d)
            fn(base,paths,geom,pairs,bridges,write,pathlib.Path(d)/"overlay.sqlite")
    def test_exact_overlay_custody_and_unknown(self):
        def f(base,paths,geom,pairs,bridges,write,out):
            base_sha=g.sha(base.read_bytes());p=write()
            result=o.build_overlay(base,*paths,p,out)
            self.assertEqual(g.sha(base.read_bytes()),base_sha)
            self.assertEqual(result["target_count"],3)
            self.assertEqual(result["declared_metadata_unresolved_count"],3)
            self.assertEqual(result["geometry_receipts"],6)
            self.assertEqual(result["admitted_geometry_receipts"],5)
            self.assertEqual(result["validated_prior_pair_rows"],2)
            self.assertEqual(result["validated_prior_host_pairs"],2)
            self.assertEqual(result["validated_prior_pairs_overlapping_hulls"],1)
            self.assertEqual(result["raw_provider_bridge_candidate_pairs"],2)
            self.assertEqual(result["csv_only_bridge_candidate_pairs"],2)
            self.assertEqual(result["counts"],{"WITHIN_PARTITION_CONSERVATIVE_CONFLICT":3})
            self.assertIn("RECEIPT_SHARED_PIXEL_WITH_HULL_OVERLAP",result["edge_counts"])
            self.assertIn("RECEIPT_SHARED_PIXEL_DISJOINT_HULL",result["edge_counts"])
            for k in ("receipt_pair_enumeration_independently_recomputed","original_fits_mask_wcs_prf_verified_by_overlay",
                      "exact_cadence_overlap_proven","bridge_source_exclusivity_proven","statistical_independence_proven"):
                self.assertFalse(result[k])
            for k in ("fap","fpp","nfpp","certified_null_controls","calibration_eligible_count"):self.assertIsNone(result[k])
            with self.assertRaises(ValueError):o.build_overlay(base,*paths,p,out)
        self.exercise(f)

    def test_reject_wrong_product_receipt_and_missing_evidence(self):
        def f(base,paths,geom,pairs,bridges,write,out):
            for field,value in (("admitted_sha256",H),("acquisition_receipt_sha256",H),("side","B"),
                                ("optimal_aperture_pixels","2"),("sha_status","UNADMITTED_TRANSFER_BYTES_RECEIPT")):
                old=geom[0]["audit"][field];geom[0]["audit"][field]=value
                with self.assertRaises(ValueError):o.build_overlay(base,*paths,write(),out)
                geom[0]["audit"][field]=old
            old=geom[0]["acquisition"]["optimal_pixels"];geom[0]["acquisition"]["optimal_pixels"]=[]
            with self.assertRaises(ValueError):o.build_overlay(base,*paths,write(),out)
            geom[0]["acquisition"]["optimal_pixels"]=old
            geom.pop()
            with self.assertRaises(ValueError):o.build_overlay(base,*paths,write(),out)
            self.assertFalse(out.exists())
        self.exercise(f)

    def test_reject_swapped_raw_coordinates_detector_and_time(self):
        def f(base,paths,geom,pairs,bridges,write,out):
            for key,val in (("camera","2"),("ccd","2"),("spacecraft_time_hulls_overlap","False"),
                            ("shared_optimal_pixels","2"),("sector","2")):
                old=pairs[0][key];pairs[0][key]=val
                with self.assertRaises(ValueError):o.build_overlay(base,*paths,write(),out)
                pairs[0][key]=old
            geom[2]["acquisition"]["optimal_pixels"]=[[7,5]]
            with self.assertRaises(ValueError):o.build_overlay(base,*paths,write(),out)
            self.assertFalse(out.exists())
        self.exercise(f)

    def test_reject_gaia_scope_unknown_raw_and_incomplete_query(self):
        def f(base,paths,geom,pairs,bridges,write,out):
            bad=bridges[0]
            for key,val in (("raw_provider_votable_sha256",None),("raw_pairs_verified",False)):
                old=bad[key];bad[key]=val
                with self.assertRaises(ValueError):o.build_overlay(base,*paths,write(),out)
                bad[key]=old
            for key,val in (("role","VALIDATION"),("query_status",["OVERFLOW"]),("rows",1),
                            ("query","SELECT dr2_source_id FROM gaiadr3.dr2_neighbourhood AS n WHERE n.dr2_source_id IN (101,104)")):
                old=bad["receipt"][key];bad["receipt"][key]=val
                with self.assertRaises(ValueError):o.build_overlay(base,*paths,write(),out)
                bad["receipt"][key]=old
            self.assertFalse(out.exists())
        self.exercise(f)

    def test_reject_source_graph_and_input_digest_mismatch(self):
        def f(base,paths,geom,pairs,bridges,write,out):
            p=write();p["base_graph_sha256"]=H
            with self.assertRaises(ValueError):o.build_overlay(base,*paths,p,out)
            p=write();p["geometry_sha256"]=H
            with self.assertRaises(ValueError):o.build_overlay(base,*paths,p,out)
            self.assertFalse(out.exists())
        self.exercise(f)

if __name__=="__main__":unittest.main()
