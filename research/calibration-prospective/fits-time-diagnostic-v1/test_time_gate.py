import collections,contextlib,io,json,os,sys,tempfile,unittest
from pathlib import Path
from unittest.mock import patch
import numpy as np
import time_gate as g
sys.path.insert(0,str(Path(__file__).resolve().parent.parent/'fpp-v5b'))
from test_source_gate_v5b import fixture
def valid():
    return {"TIMESYS":"TDB","BJDREFI":2457000,"BJDREFF":0.0,"TSTART":1000.0,"TSTOP":1001.0},[1000.,1001.]
def inputs(p=None,t=None):
    if p is None:p,t=valid()
    h=type("PIXELS",(),{"data":{"TIME":np.array(t,dtype=float)}})()
    return p,{"PIXELS":h}
class TestTime(unittest.TestCase):
    def test_exact_pinned_AST_and_valid(self):
        self.assertEqual(len(g.extract()),4)
        self.assertEqual(g.diagnose(*inputs()),"TIME_PASS")
    def test_reference_predicate(self):
        for k,v in (("TIMESYS","UTC"),("BJDREFI",2454833),("BJDREFF",.1)):
            p,t=valid();p[k]=v
            self.assertEqual(g.diagnose(*inputs(p,t)),"TIME_DECLARED_REFERENCE_FAIL")
    def test_interval_predicate(self):
        for start,stop in ((1001,1000),(float("nan"),1001),(1000,1000)):
            p,t=valid();p["TSTART"]=start;p["TSTOP"]=stop
            self.assertEqual(g.diagnose(*inputs(p,t)),"TIME_DECLARED_INTERVAL_FAIL")
    def test_no_finite(self):
        p,t=valid()
        self.assertEqual(g.diagnose(*inputs(p,[float("nan"),float("inf")])),"TIME_NO_FINITE_CADENCE")
    def test_lower_bound(self):
        p,t=valid()
        self.assertEqual(g.diagnose(*inputs(p,[999.99999,1001.])),"TIME_LOWER_BOUND_FAIL")
    def test_upper_bound(self):
        p,t=valid()
        self.assertEqual(g.diagnose(*inputs(p,[1000.,1001.00001])),"TIME_UPPER_BOUND_FAIL")
    def test_original_short_circuit_order(self):
        p,t=valid()
        self.assertEqual(g.diagnose(*inputs(p,[999.99999,1001.00001])),"TIME_LOWER_BOUND_FAIL")
        self.assertEqual(g.diagnose(*inputs(p,[np.nextafter(1000.,-np.inf),np.nextafter(1001.,np.inf)])),"TIME_PASS")
    def test_tcb_epoch_predicate(self):
        z=type("T",(),{"tcb":type("TCB",(),{"jyear":np.array([1.,1.,1.])})()})()
        with patch.object(g.actual,"Time",return_value=z):
            self.assertEqual(g.diagnose(*inputs()),"TIME_TCB_EPOCH_FAIL")
    def test_reference_exception(self):
        p,t=valid();del p["TIMESYS"]
        self.assertEqual(g.diagnose(*inputs(p,t)),"TIME_REFERENCE_EXCEPTION")
    def test_interval_exception(self):
        p,t=valid();del p["TSTART"]
        self.assertEqual(g.diagnose(*inputs(p,t)),"TIME_INTERVAL_EXCEPTION")
    def test_column_exception(self):
        p,t=valid()
        self.assertEqual(g.diagnose(p,{}),"TIME_COLUMN_EXCEPTION")
    def test_tcb_exception(self):
        with patch.object(g.actual,"Time",side_effect=RuntimeError("SECRET")):
            self.assertEqual(g.diagnose(*inputs()),"TIME_TCB_EXCEPTION")
    def test_full_byte_scope_and_wrong_sha(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";r=fixture(p,n=0)
            c=collections.Counter();g.one(p,r,c)
            self.assertEqual(c["exact_tpf"],1);self.assertEqual(c["raw_exact_layout"],1)
            self.assertEqual(c["core_hdu_full_checksum_verified"],3);self.assertEqual(c["TIME_PASS"],1)
            r["sha256"]="0"*64
            with self.assertRaises(g.Gate) as e:g.one(p,r,collections.Counter())
            self.assertEqual(e.exception.code,"TRANSFER_IDENTITY")
    def test_partial_redaction(self):
        buf=io.StringIO();err=io.StringIO()
        def partial(rows,stats):
            stats[0].update(attempted_targets=1,official_requests=1,exact_tpf=1)
            raise RuntimeError("SECRET")
        with patch.object(sys,"argv",["time_gate.py","--live"]),patch.object(g,"run_live",side_effect=partial),contextlib.redirect_stdout(buf),contextlib.redirect_stderr(err):
            code=g.main()
        v=json.loads(buf.getvalue());self.assertEqual(code,1);self.assertEqual(v["official_requests"],1)
        self.assertIsNone(v["time_receipt_complete"]);self.assertEqual(v["receipt_status"],"PARTIAL_LOWER_BOUNDS_OR_UNKNOWN")
        self.assertNotIn("SECRET",buf.getvalue()+err.getvalue())
        self.assertEqual(v["scientific_admission"],"UNCHANGED_NO_PHYSICAL_ADMISSION")
    def test_cleanup_and_whitelist(self):
        with tempfile.TemporaryDirectory() as d,patch.dict(os.environ,{"RUNNER_TEMP":d}),patch.object(g,"live_guard"):
            def fake(r,local,c):
                (local/"SECRET").write_bytes(b"SECRET")
                c.update(official_requests=1,attempted_targets=1,time_receipt_complete=1,TIME_PASS=1)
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
            root=Path(d);base=root/"research"/"calibration-prospective"/"fits-time-diagnostic-v1";base.mkdir(parents=True)
            p="a"*40;h="b"*40;ref="refs/heads/research-calibration-prospective"
            (base/"SHA256SUMS.txt").write_text("fixture")
            z={"synthetic_sha":p,"synthetic_run_id":1234,"synthetic_workflow_id":5678,"manifest_sha256":g.sha(base/"SHA256SUMS.txt")}
            (base/"LIVE-ONCE-TIME.json").write_text(json.dumps(z))
            trigger="research/calibration-prospective/fits-time-diagnostic-v1/LIVE-ONCE-TIME.json"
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
