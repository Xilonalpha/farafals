import hashlib,pathlib,tempfile,time,unittest
from unittest.mock import patch
import prf_missing as m
class Proof(unittest.TestCase):
    def test_exact_saved_geometry_requires_only_two_new_nodes(self):
        plan=m.model_plan()
        self.assertEqual(set(plan),{"tess2019107181901-prf-2-1-row0001-col1069.fits","tess2019107181901-prf-2-1-row0513-col1069.fits"})
        self.assertTrue(all("/start_s0004/cam2_ccd1/" in x["url"] for x in plan.values()))
    def test_transport_stop_and_partial_validated_custody(self):
        plan=m.model_plan();first,second=sorted(plan)
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d);out=root/"out";out.mkdir();work=root/"work";work.mkdir()
            with patch.object(m.prf,"transfer",side_effect=RuntimeError("transport")) as transfer:
                c=m.acquire(plan,out,work,time.monotonic()+50)
            self.assertEqual(transfer.call_count,1);self.assertEqual(c["unattempted"],1);self.assertEqual(c["retained"],0)
            def get(r,p):
                if r["filename"]==second:raise RuntimeError("transport")
                p.write_bytes(b"fixture")
            meta=dict(bytes=7,sha256=hashlib.sha256(b"fixture").hexdigest(),check_pass=2,check_missing=0,data_pass=2,data_missing=0,detector_header_both=True)
            with patch.object(m.prf,"transfer",side_effect=get) as transfer,patch.object(m.prf,"audit",return_value=meta):
                c=m.acquire(plan,out,work,time.monotonic()+50)
            self.assertEqual(transfer.call_count,2);self.assertEqual(c["retained"],1);self.assertTrue(c["transport_stopped"])
            self.assertEqual(m.verify_exact(out),1);self.assertEqual(c["physical_bounds"],0)
    def test_wrong_model_name_outside_frozen_set_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            out=pathlib.Path(d);p=out/"tess2019107181901-prf-2-1-row0001-col0557.fits";p.write_bytes(b"fixture")
            with self.assertRaises(m.Gate):m.verify_exact(out)
if __name__=="__main__":unittest.main()
