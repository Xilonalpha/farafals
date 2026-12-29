import collections, contextlib, hashlib, io, json, os, sys, tempfile, unittest
from pathlib import Path
from unittest.mock import patch
import numpy as np
from astropy.io import fits
import integrity_gate as g

def fixture(p,checksum=True):
    pri=fits.PrimaryHDU()
    for k,v in {"TICID":123,"SECTOR":1,"TELESCOP":"TESS","OBJECT":"TEST-A","COMMENT":"synthetic only"}.items():pri.header[k]=v
    tab=fits.BinTableHDU.from_columns([fits.Column(name="TEST",format="B",array=np.array([1,2,3],dtype=np.uint8))],name="PIXELS")
    im=fits.ImageHDU(np.array([[7,8,9]],dtype=np.uint8),name="APERTURE")
    fits.HDUList([pri,tab,im]).writeto(p,checksum=checksum)
    return dict(tic=123,sector=1,bytes=p.stat().st_size,sha256=g.sha(p))
def changed(p,offset,b):
    with p.open("r+b") as f:f.seek(offset);f.write(b)
class TestIntegrity(unittest.TestCase):
    def test_reference_example(self):
        # IAU FITS Standard v4 J.3 exact published ASCII encoded complement.
        q="hcHjjc9ghcEghc9g";raw=bytes(ord(x)-48 for x in q[1:]+q[:1])
        self.assertEqual(g.sum32(raw),0xCC3FDFE2)
        self.assertEqual(g.fold(0x33C0201D+g.sum32(raw)),0xffffffff)
        self.assertEqual(g.sum32(bytes.fromhex("ffffffff00000001")),1)
        self.assertEqual(g.sum32(bytes.fromhex("0000000100000002")),3)
        self.assertEqual(g.sum32(b"\0"*2880),0)
    def test_valid_whole_padded_records(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p)
            a=g.raw_scan(p,r);self.assertEqual(len(a),3)
            self.assertEqual([x["typ"] for x in a],["PRIMARY","PIXELS","APERTURE"])
            self.assertEqual([x["raw_checksum"] for x in a],["PASS"]*3)
            self.assertEqual([x["raw_datasum"] for x in a],["PASS"]*3)
            self.assertEqual(a[1]["span"],2880);self.assertEqual(a[2]["span"],2880)
            x,off,struct,diff,n=g.astro_verify(p,a)
            self.assertTrue(off);self.assertTrue(struct);self.assertEqual(n,3)
            self.assertTrue(all(v==["PASS"]*3 for v in x.values()))
            c=collections.Counter();g.analyze(p,r,c)
            self.assertEqual(c["target_receipt_complete"],1);self.assertEqual(c["target_all_declared_checks_agree"],1)
            self.assertEqual(c["old_flow_no_declared_failure"],1);self.assertEqual(g.sha(p),r["sha256"])
    def test_header_mutation(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p)
            pos=p.read_bytes().index(b"TEST-A");changed(p,pos,b"X")
            a=g.raw_scan(p,r);self.assertEqual(a[0]["raw_checksum"],"FAIL");self.assertEqual(a[0]["raw_datasum"],"PASS")
            with self.assertRaises(g.Gate):g.analyze(p,r,collections.Counter()) # wrong immutable SHA
    def test_data_mutation(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p);a=g.raw_scan(p,r)
            changed(p,a[1]["dat"],b"\x7f");b=g.raw_scan(p,r)
            self.assertEqual((b[1]["raw_checksum"],b[1]["raw_datasum"]),("FAIL","FAIL"))
            self.assertEqual(b[2]["raw_checksum"],"PASS")
    def test_padding_mutation(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p);a=g.raw_scan(p,r)
            changed(p,a[1]["dat"]+a[1]["span"]-1,b"\x01");b=g.raw_scan(p,r)
            self.assertEqual((b[1]["raw_checksum"],b[1]["raw_datasum"]),("FAIL","FAIL"))
    def test_missing_declarations(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p,False);a=g.raw_scan(p,r)
            self.assertTrue(all((x["raw_checksum"],x["raw_datasum"])==("MISSING","MISSING") for x in a))
            c=collections.Counter();g.analyze(p,r,c)
            self.assertEqual(c["target_ineligible"],1);self.assertEqual(c["target_receipt_complete"],1)
    def test_duplicate_keyword_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p);b=p.read_bytes()
            k=b.index(b"CHECKSUM");card=b[k:k+80];pos=b.index(b"COMMENT")
            changed(p,pos,card)
            with self.assertRaises(g.Gate):g.raw_scan(p,r)
    def test_invalid_header_padding_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p);a=g.raw_scan(p,r)
            changed(p,a[0]["dat"]-1,b"X")
            with self.assertRaises(g.Gate):g.raw_scan(p,r)
    def test_truncation_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"s.fits";r=fixture(p);p.write_bytes(p.read_bytes()[:-1])
            with self.assertRaises(g.Gate):g.raw_scan(p,r)
    def test_end_to_end_partial_unknown_and_redaction(self):
        buf=io.StringIO();err=io.StringIO()
        def partial(rows,stats):
            stats[0].update(attempted_targets=1,official_requests=1,exact_tpf=1)
            raise RuntimeError("SECRET")
        with patch.object(sys,"argv",["integrity_gate.py","--live"]),patch.object(g,"run_live",side_effect=partial),contextlib.redirect_stdout(buf),contextlib.redirect_stderr(err):
            code=g.main()
        v=json.loads(buf.getvalue());self.assertEqual(code,1);self.assertEqual(v["official_requests"],1)
        self.assertIsNone(v["raw_exact_layout"]);self.assertEqual(v["receipt_status"],"PARTIAL_LOWER_BOUNDS_OR_UNKNOWN")
        self.assertNotIn("SECRET",buf.getvalue()+err.getvalue())
    def test_get_one_attempt(self):
        r={"url":"https://archive.stsci.edu/fixed"}
        with tempfile.TemporaryDirectory() as d,patch.object(g.subprocess,"run") as m:
            m.return_value=type("X",(),{"returncode":28,"stdout":b"000","stderr":b"SECRET"})()
            c=collections.Counter()
            with self.assertRaises(g.Gate):g.get(r,Path(d)/"x",c)
            with self.assertRaises(g.Gate):g.get(r,Path(d)/"x",c)
            self.assertEqual(c["official_requests"],1);self.assertEqual(m.call_count,1)
    def test_cleanup(self):
        with tempfile.TemporaryDirectory() as d,patch.dict(os.environ,{"RUNNER_TEMP":d}),patch.object(g,"live_guard"):
            def fake(r,local,c):
                (local/"SECRET").write_bytes(b"SECRET")
                c.update(official_requests=1,attempted_targets=1,target_receipt_complete=1,target_ineligible=1)
            with patch.object(g,"run_case",side_effect=fake):
                v,code=g.run_live([{},{}],[collections.Counter(),collections.Counter()])
            self.assertEqual(code,0);self.assertEqual(v["target_ineligible"],2);self.assertEqual(v["official_requests"],2)
            self.assertEqual(list(Path(d).iterdir()),[])
            self.assertEqual(set(v),set(g.COUNT_KEYS)|{"scope","receipt_status","physical_completeness","calibrated_FPP","calibrated_NFPP","calibrated_FAP"})
    def test_guard_rejects_non_ci_and_wrong_branch(self):
        for env in ({},{"GITHUB_REF":"refs/heads/main","GITHUB_REPOSITORY":"Xilonalpha/farafals","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push"}):
            with patch.dict(os.environ,env,clear=True):
                with self.assertRaises(g.Gate):g.live_guard()
    def test_guard_single_added_trigger_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);base=root/"research"/"calibration-prospective"/"fits-integrity-v1";base.mkdir(parents=True)
            p="a"*40;h="b"*40;ref="refs/heads/research-calibration-prospective"
            (base/"SHA256SUMS.txt").write_text("fixture")
            z={"synthetic_sha":p,"synthetic_run_id":1234,"synthetic_workflow_id":5678,"manifest_sha256":g.sha(base/"SHA256SUMS.txt")}
            (base/"LIVE-ONCE-INTEGRITY.json").write_text(json.dumps(z))
            trigger="research/calibration-prospective/fits-integrity-v1/LIVE-ONCE-INTEGRITY.json"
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
