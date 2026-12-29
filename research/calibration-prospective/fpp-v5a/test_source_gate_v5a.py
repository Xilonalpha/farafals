import collections, contextlib, hashlib, io, json, os, sys, tempfile, unittest
from pathlib import Path
import numpy as np
from astropy.io import fits
from astropy.table import Table, MaskedColumn
from unittest.mock import patch
import source_gate_v5a as g

def fixture_tpf(p):
    h=fits.PrimaryHDU()
    for k,v in {"TICID":123,"SECTOR":1,"TELESCOP":"TESS","CAMERA":1,"CCD":1,"DATA_REL":1,"PROCVER":"synthetic"}.items():h.header[k]=v
    b=fits.BinTableHDU.from_columns([fits.Column(name="TIME",format="D",array=np.array([1000.,1001.]))],name="PIXELS")
    for k,v in {"TIMESYS":"TDB","BJDREFI":2457000,"BJDREFF":0.0,"TSTART":1000.,"TSTOP":1001.}.items():b.header[k]=v
    a=fits.ImageHDU(np.array([[2,0],[0,2]],dtype=np.int16),name="APERTURE")
    for k,v in {"NPIXMISS":0,"CRPIX1":1.,"CRPIX2":1.,"CRVAL1":10.,"CRVAL2":20.,"CTYPE1":"RA---TAN","CTYPE2":"DEC--TAN","CDELT1":-0.0058,"CDELT2":0.0058,"WCSNAMEP":"PHYSICAL","CTYPE1P":"LINEAR","CTYPE2P":"LINEAR","CRPIX1P":1.,"CRPIX2P":1.,"CRVAL1P":100.,"CRVAL2P":200.,"CDELT1P":1.,"CDELT2P":1.}.items():a.header[k]=v
    fits.HDUList([h,b,a]).writeto(p,checksum=True)
    return dict(tic=123,sector=1,bytes=p.stat().st_size,sha256=g.sha(p),aperture_sha256=hashlib.sha256(b"100\t200\n101\t201\n").hexdigest())

def field(ids):
    d=Table()
    for k in g.COLUMNS.split(","):
        d[k]=np.array(ids,dtype=np.int64) if k=="source_id" else np.zeros(len(ids))
    return d

class TestGate(unittest.TestCase):
    def test_exact_tpf(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"x.fits";r=fixture_tpf(p);a=g.tpf_gate(p,r,collections.Counter())
            self.assertEqual(len(a),3);self.assertLess(a[0],a[2])
    def test_bad_hash(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"x.fits";r=fixture_tpf(p);r["sha256"]="0"*64
            with self.assertRaises(g.Gate):g.tpf_gate(p,r,collections.Counter())
    def test_bad_identity(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"x.fits";r=fixture_tpf(p);r["tic"]=124
            with self.assertRaises(g.Gate):g.tpf_gate(p,r,collections.Counter())
    def test_bad_aperture(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"x.fits";r=fixture_tpf(p);r["aperture_sha256"]="0"*64
            with self.assertRaises(g.Gate):g.tpf_gate(p,r,collections.Counter())
    def test_wrong_timesys(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"x.fits";r=fixture_tpf(p)
            with fits.open(p,mode="update",checksum=True,memmap=False) as h:h["PIXELS"].header["TIMESYS"]="UTC"
            r["sha256"]=g.sha(p);r["bytes"]=p.stat().st_size
            with self.assertRaises(g.Gate):g.tpf_gate(p,r,collections.Counter())
    def test_integer_ids(self):
        ids=[9007199254740993,9007199254740995];count=Table({"n":np.array([2],dtype=np.int64)})
        self.assertEqual(g.roster_gate(count,field(ids),ids[1]),2)
        q=field(ids);q["source_id"]=np.asarray(ids,dtype=float)
        with self.assertRaises(g.Gate):g.roster_gate(count,q,ids[1])
    def test_duplicates_and_count(self):
        n=9007199254740993;c=Table({"n":np.array([2],dtype=np.int64)})
        with self.assertRaises(g.Gate):g.roster_gate(c,field([n,n]),n)
        with self.assertRaises(g.Gate):g.roster_gate(c,field([n,n+2,n+4]),n)
        with self.assertRaises(g.Gate):g.roster_gate(c,field([n,n+2]),n+4)
    def test_exofop(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"m.json";r={"tic":123,"gaia_dr3_expected":9007199254740993}
            p.write_text(json.dumps({"basic_info":{"tic_id":"123","star_names":"Gaia DR3 9007199254740993"}}))
            self.assertEqual(g.exofop_id(p,r),9007199254740993)
            p.write_text(json.dumps({"basic_info":{"tic_id":"123","star_names":"Gaia DR2 9007199254740993"}}))
            with self.assertRaises(g.Gate):g.exofop_id(p,r)
    def test_overflow(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"v.xml";p.write_text('<VOTABLE><RESOURCE><INFO name="QUERY_STATUS" value="OVERFLOW"/></RESOURCE></VOTABLE>')
            with self.assertRaises(g.Gate):g.vo(p)
    def test_covariance(self):
        r=dict(ra=1.,dec=5.,pmra=10.,pmdec=20.,ref_epoch=2016.)
        for k in ("ra_error","dec_error","pmra_error","pmdec_error"):r[k]=1.
        for _,_,k in g.CORRS:r[k]=0.
        self.assertTrue(g.covariance(r,[2018.,2020.]))
        r["pmra"]=np.ma.masked;self.assertFalse(g.covariance(r,[2020.]))
        r["pmra"]=10.;r["ra_dec_corr"]=1.1;self.assertFalse(g.covariance(r,[2020.]))
    def test_transport_timeout_closed(self):
        # No network: mock single curl failure and validate redaction/no retry.
        with tempfile.TemporaryDirectory() as d,patch("source_gate_v5a.subprocess.run") as m:
            m.return_value=type("X",(),{"returncode":28,"stdout":b"000","stderr":b"PRIVATE"})()
            c=collections.Counter()
            with self.assertRaises(g.Gate):g.get("https://archive.stsci.edu/fixed",Path(d)/"x",1024,10,c)
            self.assertEqual(m.call_count,1);self.assertEqual(c["official_requests"],1)
    def test_votable_ok(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"v.xml"
            p.write_text("""<?xml version="1.0"?>
<VOTABLE xmlns="http://www.ivoa.net/xml/VOTable/v1.3" version="1.3">
<RESOURCE type="results"><INFO name="QUERY_STATUS" value="OK"/>
<TABLE><FIELD name="source_id" ID="source_id" datatype="long"/>
<DATA><TABLEDATA><TR><TD>9007199254740993</TD></TR></TABLEDATA></DATA>
</TABLE></RESOURCE></VOTABLE>""")
            t=g.vo(p);self.assertEqual(int(t["source_id"][0]),9007199254740993)
            self.assertEqual(t["source_id"].dtype.kind,"i")
    def test_masked_source(self):
        n=9007199254740993;c=Table({"n":np.array([2],dtype=np.int64)})
        q=field([n,n+2]);q.replace_column("source_id",MaskedColumn([n,n+2],dtype=np.int64,mask=[False,True]))
        with self.assertRaises(g.Gate):g.roster_gate(c,q,n)
        c.replace_column("n",MaskedColumn([2],dtype=np.int64,mask=[True]))
        with self.assertRaises(g.Gate):g.roster_gate(c,field([n,n+2]),n)
    def test_guard_rejects_non_ci_and_wrong_branch(self):
        for env in ({},{"GITHUB_REF":"refs/heads/main","GITHUB_REPOSITORY":"Xilonalpha/farafals","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push"}):
            with patch.dict(os.environ,env,clear=True):
                with self.assertRaises(g.Gate):g.live_guard()
    def test_guard_single_added_trigger_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);base=root/"research"/"calibration-prospective"/"fpp-v5a";base.mkdir(parents=True)
            p="a"*40;h="b"*40;ref="refs/heads/research-calibration-prospective"
            (base/"SHA256SUMS.txt").write_text("fixture")
            z={"synthetic_sha":p,"synthetic_run_id":1234,"manifest_sha256":g.sha(base/"SHA256SUMS.txt")}
            (base/"LIVE-ONCE-V2.json").write_text(json.dumps(z))
            trigger="research/calibration-prospective/fpp-v5a/LIVE-ONCE-V2.json"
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
    def test_cleanup_and_aggregation(self):
        with tempfile.TemporaryDirectory() as d,patch.dict(os.environ,{"RUNNER_TEMP":d}),patch.object(g,"live_guard"):
            def fake_case(r,local,c):
                (local/"SECRET").write_bytes(b"SECRET")
                c.update(official_requests=4,attempted_targets=1,completed_scope=1)
            with patch.object(g,"run_case",side_effect=fake_case):
                result,code=g.run_live([{},{}],[collections.Counter(),collections.Counter()])
            self.assertEqual(code,0);self.assertEqual(result["official_requests"],8)
            self.assertEqual(result["completed_scope"],2);self.assertEqual(list(Path(d).iterdir()),[])
            self.assertEqual(set(result),set(g.COUNT_KEYS)|{"scope","receipt_status","physical_completeness","calibrated_FPP","calibrated_NFPP","calibrated_FAP"})
    def test_public_failure_redaction(self):
        buf=io.StringIO();err=io.StringIO()
        with patch.object(sys,"argv",["source_gate_v5a.py","--live"]),patch.object(g,"run_live",side_effect=RuntimeError("SECRET_EXTERNAL_BODY")) as live,contextlib.redirect_stdout(buf),contextlib.redirect_stderr(err):
            code=g.main()
        out=json.loads(buf.getvalue())
        live.assert_called_once()
        self.assertEqual(code,1);self.assertEqual(out["LOCAL_FAIL"],1)
        self.assertIsNone(out["official_requests"])
        self.assertEqual(out["receipt_status"],"PARTIAL_LOWER_BOUNDS_OR_UNKNOWN")
        self.assertNotIn("SECRET",buf.getvalue()+err.getvalue())
        self.assertEqual(set(out),set(g.COUNT_KEYS)|{"scope","receipt_status","physical_completeness","calibrated_FPP","calibrated_NFPP","calibrated_FAP"})
    def test_partial_unexpected_preserves_known_receipts(self):
        def partial(rows,case_stats):
            case_stats[0].update(attempted_targets=1,official_requests=3,exact_tpf=1)
            case_stats[1].update(attempted_targets=1,official_requests=4,exact_tpf=1,completed_scope=1)
            raise RuntimeError("SECRET_PARTIAL_PROVIDER_FAILURE")
        buf=io.StringIO();err=io.StringIO()
        with patch.object(sys,"argv",["source_gate_v5a.py","--live"]),patch.object(g,"run_live",side_effect=partial),contextlib.redirect_stdout(buf),contextlib.redirect_stderr(err):
            code=g.main()
        out=json.loads(buf.getvalue())
        self.assertEqual(code,1);self.assertEqual(out["official_requests"],7)
        self.assertEqual(out["attempted_targets"],2);self.assertEqual(out["exact_tpf"],2)
        self.assertEqual(out["completed_scope"],1);self.assertIsNone(out["valid_aperture_wcs"])
        self.assertEqual(out["LOCAL_FAIL"],1)
        self.assertEqual(out["receipt_status"],"PARTIAL_LOWER_BOUNDS_OR_UNKNOWN")
        self.assertNotIn("SECRET",buf.getvalue()+err.getvalue())
    def test_local_unexpected_case_not_full_receipt(self):
        result=g.aggregate([collections.Counter(official_requests=2,LOCAL_FAIL=1),collections.Counter(official_requests=4,completed_scope=1)],terminal=True)
        self.assertEqual(result["official_requests"],6)
        self.assertEqual(result["LOCAL_FAIL"],1)
        self.assertIsNone(result["exact_tpf"])
        self.assertEqual(result["receipt_status"],"PARTIAL_LOWER_BOUNDS_OR_UNKNOWN")
if __name__=="__main__":unittest.main()
