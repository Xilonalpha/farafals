import json,unittest,os,time,io,tempfile,pathlib,hashlib
from email.message import Message
from unittest.mock import patch
import aip_gaia_proof as a
import test_public_gaia_proof as t
g=a.g
def fixtures():
    meta=[{"table_name":table,"column_name":n,"datatype":t.schema_field(n)["datatype"],
           "unit":t.schema_field(n).get("unit")} for table,ns in g.TABLES.items() for n in ns]
    mf=[t.field(k,"char",size="*") for k in ("table_name","column_name","datatype","unit")]
    cf=[t.schema_field("dr2_source_id"),t.schema_field("candidate_count")]
    bf=[t.schema_field(k,{"dr2_ra":"ra","dr2_dec":"dec","dr2_ref_epoch":"ref_epoch",
                          "dr2_phot_g_mean_mag":"phot_g_mean_mag"}.get(k,k)) for k in g.BRIDGE_NAMES]
    sf=[t.schema_field(k) for k in g.SOURCE]
    return [t.as_xml([{"candidate_count":41}],[t.schema_field("candidate_count")]),t.as_xml(meta,mf),
      t.as_xml([{"dr2_source_id":t.D,"candidate_count":1}],cf),t.as_xml([t.bridge(t.E)],bf),t.as_xml([t.source(t.E)],sf)]
class AipTest(unittest.TestCase):
    def test_metadata_clone_and_seal_before_source_no_mast_token(self):
        c=a.counters();rs=fixtures();calls=[];sealed=[]
        def aip(params,media,deadline,c,token):
            self.assertEqual(token,"synthetic-only");self.assertNotIn("GAIA",os.environ)
            if len(calls)==4:self.assertEqual(sealed,[True])
            i=len(calls);calls.append(params);return rs[i]
        def mast(endpoint,params,media,deadline,c):
            self.assertEqual(endpoint,g.MAST);self.assertEqual(len(calls),2);self.assertNotIn("GAIA",os.environ)
            c["verified_response_receipts"].append({"request_sha256":"fe375a79eec868b2961c6d0b7ba87a01efff83c27669a0f453e6313cd9ceb9c0"})
            return json.dumps(t.mock_tic()).encode()
        with patch.object(a,"aip_post",side_effect=aip),patch.object(g,"post",side_effect=mast):
            a.conduct(c,1.,"synthetic-only",lambda *_:sealed.append(True),lambda _:None)
        self.assertEqual([x["MAXREC"] for x in calls],["2","42","2","2","2"])
        self.assertEqual(c["source_rows_verified"],1);self.assertEqual(c["formal_5d_covariance_valid"],1)
        self.assertIsNone(c["fap"]);self.assertFalse(c["source_exclusivity_proven"])
    def test_metadata_failure_and_prior_mismatch_stop(self):
        c=a.counters()
        with patch.object(a,"aip_post",return_value=b"<bad") as f,patch.object(g,"post") as m:
            with self.assertRaises(g.Gate):a.conduct(c,1.,"synthetic-only",lambda *_:None,a.prior_match)
        f.assert_called_once();m.assert_not_called()
        c=a.counters()
        def mast(*args):
            c["verified_response_receipts"].append({"request_sha256":"fe375a79eec868b2961c6d0b7ba87a01efff83c27669a0f453e6313cd9ceb9c0"})
            return json.dumps(t.mock_tic()).encode()
        with patch.object(a,"aip_post",side_effect=fixtures()[:2]) as f,patch.object(g,"post",side_effect=mast):
            with self.assertRaises(g.Gate):a.conduct(c,1.,"synthetic-only",lambda *_:None,a.prior_match)
        self.assertEqual(f.call_count,2);self.assertFalse(c["prior_esa_dr2_query_hashes_match"])
    def test_auth_exact_host_header_and_no_response_secret(self):
        data=fixtures()[0]
        class Response(io.BytesIO):
            status=200;headers=Message()
            def geturl(self):return a.AIP
        response=Response(data);response.headers["Content-Type"]="application/x-votable+xml"
        class Opener:
            def open(self,req,timeout):
                self.req=req;return response
        op=Opener();c=a.counters()
        with patch.object(a.urllib.request,"build_opener",return_value=op):
            a.aip_post({"QUERY":"SELECT 1"},("application/x-votable+xml",),time.monotonic()+10,c,"synthetic-only")
        self.assertEqual(op.req.full_url,a.AIP)
        self.assertEqual(op.req.get_header("Authorization"),"Token synthetic-only")
        self.assertNotIn(b"synthetic-only",op.req.data)
        self.assertNotIn("synthetic-only",json.dumps(c))
    def test_sealed_stage_survives_absent_final_aggregate(self):
        with tempfile.TemporaryDirectory() as work:
            out=pathlib.Path(work);b=b"x"*512;(out/a.custody.FILENAME).write_bytes(b)
            c=a.counters();s={"encrypted_association_receipt_sha256":hashlib.sha256(b).hexdigest(),"encrypted_association_receipt_bytes":512,"association_provider":"AIP","historical_esa_raw_identity_proven":False}
            c.update(bridge_complete=True,candidate_count=1,prior_esa_dr2_query_hashes_match=True,sealed_association=s)
            with patch.object(g,"fixture_proof") as check:a.write_stage(out,c)
            check.assert_called_once()
            aggregate=out/"missing-final.json"
            self.assertTrue(a.verify_stage(out,aggregate))
            aggregate.write_text("")
            self.assertTrue(a.verify_stage(out,aggregate))
            aggregate.write_text(json.dumps(c))
            self.assertTrue(a.verify_stage(out,aggregate))
            aggregate.write_text(json.dumps(dict(c,candidate_count=2)))
            with self.assertRaises(g.Gate):a.verify_stage(out,aggregate)
            aggregate.unlink()
            (out/a.custody.FILENAME).write_bytes(b"z"*512)
            with self.assertRaises(g.Gate):a.verify_stage(out,aggregate)
    def test_no_retry_and_token_environment_gate(self):
        c=a.counters()
        with patch.dict(os.environ,{"GAIA":"synthetic-only"}),patch.object(a,"aip_post") as f:
            with self.assertRaises(g.Gate):a.conduct(c,1.,"synthetic-only",lambda *_:None,a.prior_match)
            f.assert_not_called()
        with patch.object(a,"aip_post",side_effect=g.Gate("TIMEOUT")) as f:
            with self.assertRaises(g.Gate):a.conduct(c,1.,"synthetic-only",lambda *_:None,a.prior_match)
        f.assert_called_once()
