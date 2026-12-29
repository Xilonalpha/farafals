import json,tempfile,pathlib,unittest,hashlib
from unittest.mock import patch
import prf_recover as r
class Proof(unittest.TestCase):
    def test_exact_frozen_public_roster(self):
        z=r.exact_roster()
        self.assertEqual([(x["sector"],x["count"]) for x in z],[(20,11),(25,9),(17,2)])
        self.assertEqual(sum(x["bytes"] for x in z),5636160)
        self.assertEqual([len(r.nominal_points(x)) for x in z],[12,10,3])
    def test_grid_and_official_model_name(self):
        self.assertEqual(r.bracket(r.ROWS,1.),(1,))
        self.assertEqual(r.bracket(r.ROWS,100.),(1,513))
        self.assertEqual(r.bracket(r.COLS,557.),(557,))
        self.assertEqual(r.bracket(r.COLS,44.99),())
        self.assertEqual(r.bracket(r.ROWS,float("nan")),())
        self.assertIn("start_s0004/cam1_ccd1/tess2019107181900",r.model_key(1,1,1,45)["url"])
        self.assertIn("start_s0004/cam2_ccd4/tess2019107181901",r.model_key(2,4,1,45)["url"])
        self.assertIn("start_s0004/cam4_ccd1/tess2019107181902",r.model_key(4,1,1,45)["url"])
        with self.assertRaises(r.Gate):r.model_key(4,1,2,45)
    def test_mask_match_exact_not_bbox(self):
        x=r.exact_roster()[0];path=r.B/str(x["tic"])/"aperture.tsv"
        real=[tuple(map(int,l.split())) for l in path.read_text().splitlines() if l.strip()]
        r.raw_mask_check(x,{"geometry":{"selected_physical_rawx_rawy":real}})
        changed=real[:-1]+[(real[-1][0]+1,real[-1][1])]
        with self.assertRaises(r.Gate):r.raw_mask_check(x,{"geometry":{"selected_physical_rawx_rawy":changed}})
    def test_nominal_projection_exact_node_union(self):
        x=r.exact_roster()[0]
        vals={"CRPIX1":1.,"CRPIX2":1.,"CRVAL1":100.,"CRVAL2":40.,"CDELT1":-.005,"CDELT2":.005,
            "PC1_1":1.,"PC1_2":0.,"PC2_1":0.,"PC2_2":1.,"CRPIX1P":1.,"CRPIX2P":1.,"CRVAL1P":100.,"CRVAL2P":100.,"CDELT1P":1.,"CDELT2P":1.}
        # Synthetic WCS known origin and nominal point; four exact grid nodes.
        res={"headers":[{"CAMERA":"3","CCD":"2"}],"geometry":{"wcs_declared":vals}}
        with patch.object(r,"raw_mask_check"),patch.object(r,"nominal_points",return_value=[(100.,40.),(100.,40.)]):
            z,n=r.plan(x,res)
        self.assertEqual(n,2);self.assertEqual({(v["row"],v["col"]) for v in z.values()},{(1,45),(1,557),(513,45),(513,557)})
    def test_incremental_custody_and_tamper(self):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);out=p/"out";out.mkdir()
            src=p/"model";src.write_bytes(b"fixture")
            z=r.model_key(1,1,1,45);digest=hashlib.sha256(src.read_bytes()).hexdigest()
            meta=dict(bytes=7,sha256=digest,check_pass=2,check_missing=0,data_pass=2,data_missing=0,detector_header_both=True)
            r.persist_model(src,z,meta,out);src.unlink()
            self.assertEqual(r.verify_custody(out),1)
            rec=json.loads((out/"MODEL-CUSTODY.jsonl").read_text())
            self.assertEqual(rec["sha256"],digest)
            (out/z["filename"]).write_bytes(b"bad")
            with self.assertRaises(r.Gate):r.verify_custody(out)
    def test_transport_stop_all_later_requests_preserve_validated_models(self):
        import time
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d);out=p/"out";out.mkdir();work=p/"work";work.mkdir()
            z=r.exact_roster();m1=r.model_key(1,1,1,45);m2=r.model_key(1,1,1,557)
            planned={v["filename"]:v for v in (m1,m2)}
            c=r.counters()
            with patch.object(r,"transfer_lc",side_effect=[None,RuntimeError("transport")]) as lc,patch.object(r.ap,"audit"),patch.object(r,"plan",return_value=(planned,1+z[0]["count"])),patch.object(r.prf,"transfer") as pr:
                r.acquire(c,out,work,time.monotonic()+100)
            self.assertEqual(lc.call_count,2);self.assertEqual(pr.call_count,0)
            self.assertEqual(c["lc_unattempted"],1);self.assertEqual(c["model_unattempted"],2)
            self.assertEqual(c["transport_stop_stage"],"LC")
            self.assertEqual(c["outcome"],"PARTIAL_OR_UNAVAILABLE")
            c=r.counters()
            def transfer(model,path):
                if model==m2:raise RuntimeError("transport")
                path.write_bytes(b"fixture")
            m3=r.model_key(1,1,513,45);planned[m3["filename"]]=m3
            meta=dict(bytes=7,sha256=hashlib.sha256(b"fixture").hexdigest(),check_pass=2,check_missing=0,data_pass=2,data_missing=0,detector_header_both=True)
            with patch.object(r,"transfer_lc") as lc,patch.object(r.ap,"audit"),patch.object(r,"plan",side_effect=[(planned,1+x["count"]) for x in z]),patch.object(r.prf,"transfer",side_effect=transfer) as pr,patch.object(r.prf,"audit",return_value=meta):
                r.acquire(c,out,work,time.monotonic()+100)
            self.assertEqual(lc.call_count,3);self.assertEqual(pr.call_count,2)
            self.assertEqual(c["model_unattempted"],1);self.assertEqual(c["transport_stop_stage"],"MODEL")
            self.assertEqual(c["models_retained"],1);self.assertEqual(c["outcome"],"PARTIAL_OR_UNAVAILABLE")
            self.assertEqual(r.verify_custody(out),1)
if __name__=="__main__":unittest.main()
