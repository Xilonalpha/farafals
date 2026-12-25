import json,unittest
from unittest.mock import patch
import ari_gaia_proof as a
import test_public_gaia_proof as t
g=a.g

def fixture():
    meta=[{"table_name":table,"column_name":n,"datatype":t.schema_field(n)["datatype"],
           "unit":t.schema_field(n).get("unit")} for table,ns in g.TABLES.items() for n in ns]
    mf=[t.field(k,"char",size="*") for k in ("table_name","column_name","datatype","unit")]
    cf=[t.schema_field("dr2_source_id"),t.schema_field("candidate_count")]
    bf=[t.schema_field(k,{"dr2_ra":"ra","dr2_dec":"dec","dr2_ref_epoch":"ref_epoch",
                          "dr2_phot_g_mean_mag":"phot_g_mean_mag"}.get(k,k)) for k in g.BRIDGE_NAMES]
    sf=[t.schema_field(k) for k in g.SOURCE]
    for r in meta:
        if r["column_name"] in ("pmra","pmdec","pmra_error","pmdec_error"):r["unit"]="mas / yr"
        if r["column_name"] in ("radial_velocity","radial_velocity_error"):r["unit"]="km / s"
    for r in sf:
        if r["name"] in ("pmra","pmdec","pmra_error","pmdec_error"):r["unit"]="mas / yr"
        if r["name"] in ("radial_velocity","radial_velocity_error"):r["unit"]="km / s"
    return meta,mf,cf,bf,sf

def replies():
    meta,mf,cf,bf,sf=fixture()
    return [t.as_xml([{"candidate_count":41}],[t.schema_field("candidate_count")]),t.as_xml(meta,mf),json.dumps(t.mock_tic()).encode(),
            t.as_xml([{"dr2_source_id":t.D,"candidate_count":2}],cf),
            t.as_xml([t.bridge(t.E),t.bridge(t.F)],bf),
            t.as_xml([t.source(t.E),t.source(t.F)],sf)]

def mocked_chain(c,rs):
    calls=[]
    def fake(endpoint,params,media,deadline,c):
        i=len(calls)
        calls.append((endpoint,params))
        c["official_requests"]+=1
        c["verified_response_receipts"].append({"provider":"MAST_TIC" if endpoint==g.MAST else "ESA_DR3_TAP"})
        if i>=len(rs):raise AssertionError("EXCESS_REQUEST")
        return rs[i]
    return calls,patch.object(g,"post",side_effect=fake)

class AriProofTest(unittest.TestCase):
    def test_metadata_precedes_any_target_lookup(self):
        meta,mf,cf,bf,sf=fixture()
        c=a.counters();calls,ctx=mocked_chain(c,[replies()[0],t.as_xml(meta[:-1],mf)])
        with ctx:
            with self.assertRaises(g.Gate):a.conduct(c,1.)
        self.assertEqual(len(calls),2);self.assertEqual(calls[0][0],a.ARI)
        self.assertIn("TAP_SCHEMA.columns",calls[0][1]["QUERY"])
        self.assertNotIn(str(g.TIC),calls[0][1]["QUERY"])
        self.assertFalse(c["ari_metadata_preflight_complete"])
        self.assertFalse(c["public_tic_identity_verified"])
        self.assertEqual(c["verified_response_receipts"][0]["provider"],"ARI_DR3_TAP")

    def test_metadata_count_sentinel_rejects_mismatch_and_overflow(self):
        cf=[t.schema_field("candidate_count")]
        for reply in (t.as_xml([{"candidate_count":40}],cf),
                      t.as_xml([{"candidate_count":42}],cf),
                      t.as_xml([],cf),
                      t.as_xml([{"candidate_count":41},{"candidate_count":41}],cf),
                      replies()[0].replace(b'value="OK"',b'value="OVERFLOW"')):
            c=a.counters();calls,ctx=mocked_chain(c,[reply])
            with ctx:
                with self.assertRaises(g.Gate):a.conduct(c,1.)
            self.assertEqual(len(calls),1)
            self.assertEqual(calls[0][1]["MAXREC"],"2")
            self.assertFalse(c["ari_metadata_preflight_complete"])
            self.assertFalse(c["public_tic_identity_verified"])

    def test_strict_documented_equivalent_units(self):
        prior=(g.ESA,g.PM,g.RV)
        with a.exact_ari():
            self.assertEqual(g.ESA,a.ARI)
            g.verify_decl("pmra","DOUBLE","mas / yr")
            g.verify_decl("radial_velocity","REAL","km / s")
            for name,typ,unit in (("pmra","DOUBLE",""),("pmra","DOUBLE","arcsec/yr"),
                                  ("radial_velocity","REAL","m/s"),("source_id","DOUBLE",""),
                                  ("ra","DOUBLE","rad")):
                with self.assertRaises(g.Gate):g.verify_decl(name,typ,unit)
        self.assertEqual((g.ESA,g.PM,g.RV),prior)

    def test_full_metadata_first_six_call_chain(self):
        c=a.counters();calls,ctx=mocked_chain(c,replies())
        with ctx:a.conduct(c,1.)
        self.assertEqual([x[0] for x in calls],[a.ARI,a.ARI,g.MAST,a.ARI,a.ARI,a.ARI])
        self.assertEqual(c["official_requests"],6)
        self.assertTrue(c["ari_metadata_preflight_complete"])
        self.assertEqual(c["metadata_fields_verified"],41)
        self.assertEqual(json.loads(calls[2][1]["request"])["params"]["filters"][0]["values"],[g.TIC])
        self.assertEqual([calls[i][1]["MAXREC"] for i in (0,1,3,4,5)],["2","42","2","3","3"])
        self.assertIn("LEFT OUTER JOIN gaiadr3.dr2_neighbourhood",calls[3][1]["QUERY"])
        self.assertNotIn("TOP",calls[4][1]["QUERY"].upper());self.assertNotIn("TOP",calls[5][1]["QUERY"].upper())
        self.assertEqual(c["candidate_count"],2);self.assertEqual(c["source_rows_verified"],2)
        self.assertEqual(c["formal_5d_covariance_valid"],2)
        self.assertEqual(c["outcome"],"CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE")
        self.assertEqual([r["provider"] for r in c["verified_response_receipts"]],
                         ["ARI_DR3_TAP","ARI_DR3_TAP","MAST_TIC","ARI_DR3_TAP","ARI_DR3_TAP","ARI_DR3_TAP"])
        self.assertFalse(c["full_6d_covariance_verified"]);self.assertFalse(c["source_exclusivity_proven"])
        self.assertFalse(c["aperture_prf_membership_verified"]);self.assertFalse(c["statistical_independence_proven"])
        self.assertIsNone(c["fap"]);self.assertIsNone(c["fpp"]);self.assertIsNone(c["nfpp"])

    def test_zero_and_incomplete_bridge_stop(self):
        meta,mf,cf,bf,sf=fixture();rs=replies()
        rs[3]=t.as_xml([{"dr2_source_id":t.D,"candidate_count":0}],cf)
        missing=t.bridge(t.E);missing.update(dr3_source_id=None,angular_distance=None,
            magnitude_difference=None,proper_motion_propagation=None)
        rs[4]=t.as_xml([missing],bf)
        c=a.counters();calls,ctx=mocked_chain(c,rs[:5])
        with ctx:
            with self.assertRaises(g.Gate) as cm:a.conduct(c,1.)
        self.assertEqual(cm.exception.code,"NO_CATALOGUE_LINK");self.assertEqual(len(calls),5)
        self.assertTrue(c["bridge_complete"]);self.assertEqual(c["candidate_count"],0)
        rs=replies();rs[4]=t.as_xml([t.bridge(t.E)],bf)
        c=a.counters();calls,ctx=mocked_chain(c,rs[:5])
        with ctx:
            with self.assertRaises(g.Gate) as cm:a.conduct(c,1.)
        self.assertEqual(cm.exception.code,"BRIDGE_INCOMPLETE");self.assertEqual(len(calls),5)
        self.assertFalse(c["bridge_complete"])

    def test_source_rows_must_match_complete_candidate_set(self):
        meta,mf,cf,bf,sf=fixture();rs=replies()
        rs[5]=t.as_xml([t.source(t.E)],sf)
        c=a.counters();calls,ctx=mocked_chain(c,rs)
        with ctx:
            with self.assertRaises(g.Gate) as cm:a.conduct(c,1.)
        self.assertEqual(cm.exception.code,"SOURCE_INCOMPLETE");self.assertEqual(len(calls),6)
        self.assertEqual(c["source_rows_verified"],0)

    def test_live_guard_reuses_exact_marker_in_ari_directory(self):
        prior=g.BASE
        def fake():
            self.assertEqual(g.BASE,a.BASE)
            return {"synthetic_run_id":17}
        with patch.object(g,"live_guard",side_effect=fake):
            self.assertEqual(a.live_guard(),{"synthetic_run_id":17})
        self.assertEqual(g.BASE,prior)
        with patch.object(g,"live_guard",side_effect=g.Gate("LOCAL_FAIL")):
            with self.assertRaises(g.Gate):a.live_guard()
        self.assertEqual(g.BASE,prior)

if __name__=="__main__":unittest.main()
