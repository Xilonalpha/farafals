import json,math,tempfile,pathlib,time,unittest
from unittest.mock import patch
import numpy as np
import prf_envelope as e
class Proof(unittest.TestCase):
    def test_exact_published_original_inventory(self):
        inv=e.model_inventory()
        self.assertEqual(len(inv),12)
        self.assertTrue(all(a.shape==b.shape==(81,13,13) for a,b,_ in inv.values()))
    def test_bilinear_interpolation_analytic_oracle(self):
        inv={}
        for row in (1,513):
            for col in (45,557):
                z=e.prior.model_key(2,1,row,col)
                val=2+row/512+col/512
                inv[z["filename"]]=(np.full((81,13,13),val),np.full((81,13,13),val*.1),"x"*64)
        a,u,refs=e.field_planes(2,1,173.,129.,inv)
        self.assertEqual(len(refs),4)
        self.assertTrue(np.allclose(a,2+129/512+173/512,rtol=0,atol=1e-14))
        self.assertTrue(np.allclose(u,a*.1,rtol=0,atol=1e-14))
    def test_81_discrete_samples_and_error_box_analytic(self):
        m=np.ones((81,13,13));u=np.full_like(m,.1)
        mask={(100,200),(106,206),(107,207)}
        r=e.envelope(m,u,mask,100.1,200.1)
        self.assertEqual(r["discrete_samples"],81)
        self.assertAlmostEqual(r["in_stamp_min"],2/169)
        self.assertAlmostEqual(r["in_stamp_max"],2/169)
        self.assertAlmostEqual(r["illustrative_error_box_min"],1.8/(1.8+167*1.1))
        self.assertAlmostEqual(r["illustrative_error_box_max"],2.2/(2.2+167*.9))
        # Verify changes across actual distinct discrete samples.
        for i in range(81):m[i,6,6]=i+1
        z=e.envelope(m,np.zeros_like(m),{(100,200)},100.1,200.1)
        self.assertAlmostEqual(z["in_stamp_min"],1/169)
        self.assertAlmostEqual(z["in_stamp_max"],81/(168+81))
    def test_half_pixel_and_finite_stamp_edge_no_wrap(self):
        m=np.ones((81,13,13));u=np.zeros_like(m)
        z=e.envelope(m,u,{(94,194)},100.5,200.5)
        self.assertEqual(z["discrete_samples"],324)
        self.assertEqual(z["in_stamp_min"],0)
        self.assertAlmostEqual(z["in_stamp_max"],1/169)
        q=e.envelope(m,u,{(999,999)},100.1,200.1)
        self.assertEqual(q["in_stamp_min"],0);self.assertEqual(q["in_stamp_max"],0)
        # Discrete zero remains an explicit finite-stamp number, not an astrophysical exclusion.
        self.assertEqual(e.relative_capacity({"a":0,"b":0},{"a":0,"b":1},1.,.1,"a","b"),[0.,None])
        self.assertEqual(e.relative_capacity({"a":None,"b":1},{"a":1,"b":1},1.,.1,"a","b"),[None,None])
    def test_transport_stop_and_partial_geometry_receipt(self):
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d);out=root/"out";out.mkdir();work=root/"work";work.mkdir()
            r=e.prior.exact_roster()[0];folder=e.prior.B/str(r["tic"])
            mask=[list(map(int,l.split())) for l in (folder/"aperture.tsv").read_text().splitlines() if l.strip()]
            geo=dict(schema="PUBLIC_NOMINAL_LC_GEOMETRY_V1",sector=r["sector"],lc_sha256=r["sha256"],
                nominal_xy=[{"ordinal":i,"rawx":100.,"rawy":200.} for i in range(1+r["count"])],
                stars_sha256=e.prior.sha(folder/"stars.csv"),archived_mask_sha256=e.prior.sha(folder/"aperture.tsv"),
                source_identity_verified=False,actual_epoch_covariance_verified=False,physical_bounds_verified=False,mask=mask)
            c=e.counters()
            with patch.object(e.prior,"transfer_lc",side_effect=[None,RuntimeError("transport")]) as get,patch.object(e.ap,"audit"),patch.object(e,"field_geometry",return_value=geo),patch.object(e,"evaluate",side_effect=e.Gate("synthetic failure")):
                e.acquire(c,{},out,work,time.monotonic()+100)
            self.assertEqual(get.call_count,2);self.assertEqual(c["lc_unattempted"],1)
            self.assertTrue(c["transport_stopped"]);self.assertEqual(c["field_metadata"],1)
            self.assertEqual(c["field_evaluations"],0);self.assertEqual(c["unresolved_sources"],22)
            self.assertEqual(e.verify_records(out),1)
            got=json.loads((out/"RECEIPT-SHA256.jsonl").read_text())
            self.assertEqual(got["filename"],"sector20-geometry.json")
            self.assertEqual(got["sha256"],e.prior.sha(out/got["filename"]))
if __name__=="__main__":unittest.main()
