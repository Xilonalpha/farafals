import collections,contextlib,hashlib,io,json,os,sys,tempfile,unittest
from pathlib import Path
from unittest.mock import patch
import parity_gate as g
BASE=Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"checksum-only-synthetic-v1"))
from test_checksum_only import make
sys.path.insert(0,str(BASE.parent/"fits-integrity-v1"))
from test_integrity_gate import fixture
def roster(p):
    return dict(tic=123,sector=1,bytes=p.stat().st_size,sha256=g.sha(p))
class TestParity(unittest.TestCase):
    def test_nonzero_checksum_only(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";make(p,b"\x01\x02\x03\x04\x05")
            c=collections.Counter();g.classify(p,roster(p),c)
            self.assertEqual(c["target_receipt_complete"],1);self.assertEqual(c["target_all_present_cards_verified"],1)
            self.assertEqual(c["target_complete_hdu_checksum_coverage"],1);self.assertEqual(c["target_has_missing_datasum"],1)
            self.assertEqual(c["PRIMARY_ABSENT_DATASUM_NONZERO_PADDED_SUM"],1)
            self.assertEqual(c["PRIMARY_ABSENT_DATASUM_MECHANISM_CONFIRMED"],1)
            self.assertEqual(c["PRIMARY_RAW_DATASUM_MISSING"],1);self.assertEqual(c["PRIMARY_CFITSIO_DATASUM_MISSING"],1)
            self.assertEqual(c["PRIMARY_CFITSIO_RAW_SUM_EXACT_PARITY"],1)
            self.assertEqual(c["target_mechanism_evidence_complete"],1)
    def test_zero_control(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";make(p,b"")
            c=collections.Counter();g.classify(p,roster(p),c)
            self.assertEqual(c["PRIMARY_ABSENT_DATASUM_ZERO_CONTROL_CONFIRMED"],1)
            self.assertEqual(c["target_mechanism_evidence_complete"],1)
    def test_multi_hdu_offsets_and_checksums(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";r=fixture(p)
            c=collections.Counter();g.classify(p,r,c)
            self.assertEqual(c["raw_hdus_checked"],3);self.assertEqual(c["cfitsio_offsets_agree"],1)
            self.assertEqual(c["astropy_offsets_agree"],1)
            self.assertEqual(c["target_complete_hdu_checksum_coverage"],1)
            self.assertEqual(c["target_all_present_cards_verified"],1)
            for h in ("PRIMARY","PIXELS","APERTURE"):
                self.assertEqual(c[f"{h}_CFITSIO_CHECKSUM_PASS"],1)
                self.assertEqual(c[f"{h}_CFITSIO_DATASUM_PASS"],1)
                self.assertEqual(c[f"{h}_CFITSIO_RAW_SUM_EXACT_PARITY"],1)
    def test_missing_not_pass(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";make(p,b"\x01",False,False)
            c=collections.Counter();g.classify(p,roster(p),c)
            self.assertEqual(c["PRIMARY_RAW_CHECKSUM_MISSING"],1)
            self.assertEqual(c["PRIMARY_CFITSIO_CHECKSUM_MISSING"],1)
            self.assertEqual(c["target_all_present_cards_verified"],0)
            self.assertEqual(c["target_complete_hdu_checksum_coverage"],0)
            self.assertEqual(c["target_has_missing_hdu_checksum"],1)
    def test_raw_fail_not_waived(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";make(p,b"\x01\x02\x03\x04\x05")
            a=bytearray(p.read_bytes());a[2880]^=1;p.write_bytes(a)
            c=collections.Counter();g.classify(p,roster(p),c)
            self.assertEqual(c["PRIMARY_RAW_CHECKSUM_FAIL"],1)
            self.assertEqual(c["PRIMARY_CFITSIO_CHECKSUM_FAIL"],1)
            self.assertEqual(c["target_all_present_cards_verified"],0)
            self.assertEqual(c["target_present_declaration_failure_or_disagreement"],1)
    def test_partial_redaction(self):
        buf=io.StringIO();err=io.StringIO()
        def partial(rows,stats):
            stats[0].update(attempted_targets=1,official_requests=1,exact_tpf=1)
            raise RuntimeError("SECRET")
        with patch.object(sys,"argv",["parity_gate.py","--live"]),patch.object(g,"run_live",side_effect=partial),contextlib.redirect_stdout(buf),contextlib.redirect_stderr(err):
            code=g.main()
        v=json.loads(buf.getvalue());self.assertEqual(code,1);self.assertEqual(v["official_requests"],1)
        self.assertIsNone(v["raw_exact_layout"]);self.assertEqual(v["receipt_status"],"PARTIAL_LOWER_BOUNDS_OR_UNKNOWN")
        self.assertNotIn("SECRET",buf.getvalue()+err.getvalue())
        self.assertEqual(v["scientific_admission"],"UNCHANGED_INELIGIBLE_PENDING_REVIEW")
    def test_cleanup_and_whitelist(self):
        with tempfile.TemporaryDirectory() as d,patch.dict(os.environ,{"RUNNER_TEMP":d}),patch.object(g,"live_guard"):
            def fake(r,local,c):
                (local/"SECRET").write_bytes(b"SECRET")
                c.update(official_requests=1,attempted_targets=1,target_receipt_complete=1)
            with patch.object(g,"run_case",side_effect=fake):
                v,code=g.run_live([{},{}],[collections.Counter(),collections.Counter()])
            self.assertEqual(code,0);self.assertEqual(v["official_requests"],2);self.assertEqual(list(Path(d).iterdir()),[])
            self.assertEqual(set(v),set(g.COUNT_KEYS)|{"scope","receipt_status","scientific_admission","physical_completeness","calibrated_FPP","calibrated_NFPP","calibrated_FAP"})
    def test_guard_rejects_non_ci_and_wrong_branch(self):
        for env in ({},{"GITHUB_REF":"refs/heads/main","GITHUB_REPOSITORY":"Xilonalpha/farafals","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push"}):
            with patch.dict(os.environ,env,clear=True):
                with self.assertRaises(g.Gate):g.live_guard()
    def test_guard_single_added_trigger_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);base=root/"research"/"calibration-prospective"/"fits-cfitsio-parity-v1";base.mkdir(parents=True)
            p="a"*40;h="b"*40;ref="refs/heads/research-calibration-prospective"
            (base/"SHA256SUMS.txt").write_text("fixture")
            z={"synthetic_sha":p,"synthetic_run_id":1234,"synthetic_workflow_id":5678,"manifest_sha256":g.sha(base/"SHA256SUMS.txt")}
            (base/"LIVE-ONCE-PARITY.json").write_text(json.dumps(z))
            trigger="research/calibration-prospective/fits-cfitsio-parity-v1/LIVE-ONCE-PARITY.json"
            # Representative GitHub Actions event: no added/removed/modified keys.
            e={"before":p,"after":h,"ref":ref,"forced":False,"commits":[{"id":h}]}
            ev=root/"event.json";ev.write_text(json.dumps(e))
            env={"GITHUB_REF":ref,"GITHUB_REPOSITORY":"Xilonalpha/farafals","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push","GITHUB_SHA":h,"GITHUB_EVENT_PATH":str(ev)}
            def reply(stdout):return type("X",(),{"returncode":0,"stdout":stdout.encode()})()
            def git_results(parents=(p,),delta="A\t"+trigger+"\n",head=h):
                hdr="tree "+"c"*40+"\n"+"".join("parent "+v+"\n" for v in parents)+"\ncommit fixture\n"
                return [reply(head+"\n"),reply(hdr),reply(delta)]
            with patch.dict(os.environ,env,clear=True),patch.object(g,"BASE",base),patch.object(g.subprocess,"run") as m:
                m.side_effect=git_results();self.assertEqual(g.live_guard(),z)
                self.assertEqual(m.call_args_list[0].args[0],["git","rev-parse","HEAD"])
                self.assertEqual(m.call_args_list[1].args[0],["git","cat-file","-p",h])
                self.assertEqual(m.call_args_list[2].args[0],["git","diff","--name-status","--no-renames",p,h,"--"])
                # A changed trigger, extra change, merge, wrong parent, wrong HEAD,
                # wrong pushed commit or multi-commit event must all stop.
                for options in ({"delta":"M\t"+trigger+"\n"},
                                {"delta":"A\t"+trigger+"\nM\tsource_gate_v5a.py\n"},
                                {"parents":(p,"d"*40)},{"parents":("d"*40,)},{"head":"d"*40}):
                    m.side_effect=git_results(**options)
                    with self.assertRaises(g.Gate):g.live_guard()
                m.side_effect=git_results()
                e["commits"][0]["id"]="d"*40;ev.write_text(json.dumps(e))
                with self.assertRaises(g.Gate):g.live_guard()
                e["commits"]=[{"id":h},{"id":"d"*40}];ev.write_text(json.dumps(e))
                with self.assertRaises(g.Gate):g.live_guard()
if __name__=="__main__":unittest.main()
