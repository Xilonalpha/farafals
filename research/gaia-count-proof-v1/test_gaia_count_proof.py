import hashlib,json,os,pathlib,tempfile,unittest
from unittest.mock import patch
import gaia_count_proof as d
import public_gaia_proof as g
from test_public_gaia_proof import D,E,F,mock_tic,schema_field,as_xml,bridge,source,xml

def responses(n=41,link=True,metadata_missing=False,metadata_overflow=False):
    cf=[schema_field("declaration_count","candidate_count")]
    meta=[{"table_name":t,"column_name":n,"datatype":schema_field(n)["datatype"],
        "unit":schema_field(n).get("unit")} for t,ns in g.TABLES.items() for n in ns]
    if metadata_missing:meta=meta[:-1]
    mf=[{"name":k,"datatype":"char","arraysize":"*"} for k in ("table_name","column_name","datatype","unit")]
    md=as_xml(meta,mf)
    if metadata_overflow:md=md.replace(b"</RESOURCE>",b'<INFO name="QUERY_STATUS" value="OVERFLOW"/></RESOURCE>')
    count=[schema_field("dr2_source_id"),schema_field("candidate_count")]
    bf=[schema_field(k,{"dr2_ra":"ra","dr2_dec":"dec","dr2_ref_epoch":"ref_epoch","dr2_phot_g_mean_mag":"phot_g_mean_mag"}.get(k,k)) for k in g.BRIDGE_NAMES]
    sf=[schema_field(k) for k in g.SOURCE]
    if link:
        br=[bridge(E),bridge(F)];candidates=2
    else:
        z=bridge(E);z.update(dr3_source_id=None,angular_distance=None,magnitude_difference=None,proper_motion_propagation=None)
        br=[z];candidates=0
    return [as_xml([{"declaration_count":n}],cf),md,json.dumps(mock_tic()).encode(),
        as_xml([{"dr2_source_id":D,"candidate_count":candidates}],count),as_xml(br,bf),as_xml([source(E),source(F)],sf)]

def fake_chain(replies,calls):
    def fake(endpoint,params,media,deadline,c):
        i=len(calls);calls.append((endpoint,params));c["official_requests"]+=1
        if i>=len(replies):raise AssertionError("extra request")
        return replies[i]
    return fake

class CountProofTest(unittest.TestCase):
    def test_exact_metadata_count_first_sentinel_full_chain(self):
        calls=[];c=d.counters()
        with patch.object(g,"post",side_effect=fake_chain(responses(),calls)):d.conduct(c,1.)
        self.assertEqual(len(calls),6)
        self.assertEqual([x[0] for x in calls],[g.ESA,g.ESA,g.MAST,g.ESA,g.ESA,g.ESA])
        self.assertEqual([calls[i][1]["MAXREC"] for i in (0,1,3,4,5)],["2","42","2","3","3"])
        self.assertEqual(calls[0][1]["QUERY"],d.metadata_count_query())
        self.assertEqual(calls[1][1]["QUERY"],g.metadata_query())
        self.assertEqual(json.loads(calls[2][1]["request"])["params"]["filters"][0]["values"],[g.TIC])
        self.assertTrue(all("TOP" not in p["QUERY"].upper() for ep,p in calls if ep==g.ESA))
        self.assertEqual(c["metadata_declaration_count"],41);self.assertEqual(c["metadata_fields_verified"],41)
        self.assertEqual(c["candidate_count"],2);self.assertEqual(c["formal_5d_covariance_valid"],2)
        self.assertEqual(c["outcome"],"CANDIDATE_ROWS_AND_FORMAL_5D_COMPLETE")
        self.assertFalse(c["source_exclusivity_proven"]);self.assertFalse(c["aperture_prf_membership_verified"])
        self.assertIsNone(c["fap"]);self.assertIsNone(c["fpp"]);self.assertIsNone(c["nfpp"])

    def test_count_mismatch_no_target_or_source(self):
        for n in (0,40,42,100):
            calls=[];c=d.counters()
            with patch.object(g,"post",side_effect=fake_chain(responses(n=n),calls)):
                with self.assertRaises(d.CountGate) as e:d.conduct(c,1.)
            self.assertEqual(e.exception.code,"METADATA_COUNT_MISMATCH")
            self.assertEqual(len(calls),1);self.assertEqual(c["metadata_declaration_count"],n)
            self.assertFalse(c["public_tic_identity_verified"]);self.assertEqual(c["metadata_fields_verified"],0)

    def test_metadata_overflow_and_missing_field_stop_before_tic(self):
        for kw,code in (({"metadata_missing":True},"TAP_SCHEMA"),({"metadata_overflow":True},"TAP_STATUS")):
            calls=[];c=d.counters()
            with patch.object(g,"post",side_effect=fake_chain(responses(**kw),calls)):
                with self.assertRaises(g.Gate) as e:d.conduct(c,1.)
            self.assertEqual(e.exception.code,code)
            self.assertEqual(len(calls),2);self.assertFalse(c["public_tic_identity_verified"])
            self.assertEqual(c["metadata_fields_verified"],0)

    def test_zero_candidate_no_source_query_sentinel_two(self):
        calls=[];c=d.counters()
        with patch.object(g,"post",side_effect=fake_chain(responses(link=False),calls)):
            with self.assertRaises(g.Gate) as e:d.conduct(c,1.)
        self.assertEqual(e.exception.code,"NO_CATALOGUE_LINK")
        self.assertEqual(len(calls),5)
        self.assertEqual(calls[4][1]["MAXREC"],"2")
        self.assertEqual(c["candidate_count"],0);self.assertEqual(c["source_rows_verified"],0)
        self.assertIsNone(c["source_rows_maxrec"])

    def test_missing_source_and_invalid_count_fail_closed(self):
        fields={"declaration_count":schema_field("declaration_count","candidate_count")}
        for rows in ([],[{"declaration_count":-1}],[{"declaration_count":1},{"declaration_count":2}]):
            with self.assertRaises(d.CountGate):d.metadata_count(rows,fields)
        rs=responses();sf=[schema_field(k) for k in g.SOURCE];rs[-1]=as_xml([source(E)],sf)
        calls=[];c=d.counters()
        with patch.object(g,"post",side_effect=fake_chain(rs,calls)):
            with self.assertRaises(g.Gate) as e:d.conduct(c,1.)
        self.assertEqual(e.exception.code,"SOURCE_INCOMPLETE")
        self.assertEqual(len(calls),6);self.assertEqual(c["source_rows_verified"],0)

    def test_exact_guard_single_new_marker(self):
        with tempfile.TemporaryDirectory() as x:
            root=pathlib.Path(x);base=root/"research"/"gaia-count-proof-v1";base.mkdir(parents=True)
            manifest=base/"SHA256SUMS.txt";manifest.write_text("synthetic")
            parent="a"*40;head="b"*40
            marker=base/"LIVE-ONCE-COUNT.json";marker.write_text(json.dumps({"synthetic_sha":parent,"synthetic_run_id":1,
                "synthetic_workflow_id":2,"manifest_sha256":hashlib.sha256(manifest.read_bytes()).hexdigest()}))
            event=root/"event.json";event.write_text(json.dumps({"before":parent,"after":head,"ref":"refs/heads/research-calibration-prospective",
                "forced":False,"commits":[{"id":head}]}))
            env={"GITHUB_REF":"refs/heads/research-calibration-prospective","GITHUB_REPOSITORY":"Xilonalpha/farafals",
                "GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push","GITHUB_SHA":head,"GITHUB_EVENT_PATH":str(event)}
            delta=("A\t"+str(marker.relative_to(root))+"\n").encode()
            def git(*args):
                if args[0]=="rev-parse":return (head+"\n").encode()
                if args[0]=="cat-file":return ("tree "+("c"*40)+"\nparent "+parent+"\n\nx").encode()
                if args[0]=="diff":return delta
                raise AssertionError("unexpected git")
            with patch.dict(os.environ,env,clear=True),patch.object(d,"BASE",base),patch.object(d,"ROOT",root),patch.object(d,"git",side_effect=git):
                self.assertEqual(d.live_guard()["synthetic_sha"],parent)
                delta+=b"M\tother\n"
                with self.assertRaises(g.Gate):d.live_guard()

if __name__=="__main__":unittest.main()
