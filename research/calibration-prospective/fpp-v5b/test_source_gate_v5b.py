import collections,contextlib,hashlib,io,json,os,shutil,sys,tempfile,unittest
from pathlib import Path
from unittest.mock import patch
import numpy as np
from astropy.io import fits
from astropy.table import Table
import source_gate_v5b as g
BASE=Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"fpp-v5a"))
from test_source_gate_v5a import fixture_tpf,field
sys.path.insert(0,str(BASE.parent/"checksum-only-synthetic-v1"))
from test_checksum_only import ones,encode_complement
def fixture(p,n=1,aux_name="TARGET COSMIC RAY",aux_form="E",crspoc=True,drop_core=False):
    a=p.with_name("base.fits");r=fixture_tpf(a)
    with fits.open(a,memmap=False) as hd:
        hd[0].header["CRSPOC"]=crspoc
        cols=[fits.Column(name="CADENCENO",format="J",array=np.arange(n,dtype=np.int32)),
              fits.Column(name="RAWX",format="I",array=np.zeros(n,dtype=np.int16)),
              fits.Column(name="RAWY",format="I",array=np.zeros(n,dtype=np.int16)),
              fits.Column(name="COSMIC_RAY",format=aux_form,array=np.zeros(n,dtype=np.float32))]
        hd.append(fits.BinTableHDU.from_columns(cols,name=aux_name))
        hd.writeto(p,checksum=True)
    a.unlink()
    rows=g.raw.raw_scan(p,r);b=bytearray(p.read_bytes())
    # Remove DATASUM from all, remove CHECKSUM from auxiliary, re-encode
    # cores independently over final original bytes; no Astropy private helper.
    for i,x in enumerate(rows):
        start=x["hdr"];end=x["dat"]+x["span"];positions={}
        for off in range(start,x["dat"],80):
            tag=bytes(b[off:off+8]).decode("ascii").strip()
            if tag in ("CHECKSUM","DATASUM"):positions[tag]=off
            if tag=="END":break
        assert set(positions)=={"CHECKSUM","DATASUM"}
        off=positions["DATASUM"]
        b[off:off+80]=b"COMMENT synthetic omitted DATASUM".ljust(80,b" ")
        off=positions["CHECKSUM"]
        if i==3 or (drop_core and i==1):
            b[off:off+80]=b"COMMENT synthetic omitted CHECKSUM".ljust(80,b" ")
        else:
            assert b[off+10:off+11]==b"'"
            b[off+11:off+27]=b"0"*16
            b[off+11:off+27]=encode_complement(0xffffffff^ones(bytes(b[start:end])))
            assert ones(bytes(b[start:end]))==0xffffffff
    p.write_bytes(b);r.update(bytes=p.stat().st_size,sha256=g.sha(p),ra="10.0",dec="20.0",gaia_dr3_expected=9007199254740993)
    return r
class TestV5B(unittest.TestCase):
    def test_nonempty_aux_geometry_only(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";r=fixture(p,n=1);c=collections.Counter()
            ep=g.geometry(p,r,c)
            self.assertEqual(len(ep),3);self.assertEqual(c["geometry_input_scope_admitted"],1)
            self.assertEqual(c["core_hdu_full_checksum_verified"],3);self.assertEqual(c["core_missing_datasum"],3)
            self.assertEqual(c["auxiliary_checksum_missing"],1);self.assertEqual(c["auxiliary_nonempty_unused"],1)
            self.assertEqual(c["target_complete_hdu_checksum_coverage"],0)
            self.assertEqual(c["auxiliary_correction_values_not_interpreted"],1)
            self.assertEqual(c["valid_aperture_wcs"],1);self.assertEqual(c["valid_declared_time_reference_and_range"],1)
    def test_empty_aux_geometry_only(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";r=fixture(p,n=0);c=collections.Counter();g.geometry(p,r,c)
            self.assertEqual(c["auxiliary_empty"],1);self.assertEqual(c["geometry_input_scope_admitted"],1)
    def test_unknown_aux_name_blocks(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";r=fixture(p,aux_name="UNKNOWN");c=collections.Counter()
            with self.assertRaises(g.Gate) as e:g.geometry(p,r,c)
            self.assertEqual(e.exception.code,"UNUSED_AUXILIARY_SCOPE");self.assertEqual(c["geometry_input_scope_admitted"],0)
    def test_wrong_aux_schema_blocks(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";r=fixture(p,aux_form="D");c=collections.Counter()
            with self.assertRaises(g.Gate) as e:g.geometry(p,r,c)
            self.assertEqual(e.exception.code,"UNUSED_AUXILIARY_SCOPE")
    def test_conflicting_cosmic_ray_flag_blocks(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";r=fixture(p,n=1,crspoc=False);c=collections.Counter()
            with self.assertRaises(g.Gate) as e:g.geometry(p,r,c)
            self.assertEqual(e.exception.code,"UNUSED_AUXILIARY_SCOPE")
    def test_core_missing_does_not_enter_catalog(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);p=root/"synthetic.fits";r=fixture(p,drop_core=True);c=collections.Counter()
            def get(r,dest,c):shutil.copyfile(p,dest);c["official_requests"]+=1
            q=root/"tmp";q.mkdir()
            with patch.object(g.raw,"get",side_effect=get),patch.object(g.v5,"get") as external:
                g.run_case(r,q,c)
            external.assert_not_called();self.assertEqual(c["official_requests"],1);self.assertEqual(c["geometry_input_scope_admitted"],0)
    def test_geometry_and_catalog_bound_mock(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);p=root/"synthetic.fits";r=fixture(p);c=collections.Counter()
            def get(r,dest,c):shutil.copyfile(p,dest);c["official_requests"]+=1
            def ext(url,dest,limit,seconds,c,params=None):
                c["official_requests"]+=1
                if params is None:dest.write_text(json.dumps({"basic_info":{"tic_id":"123","star_names":"Gaia DR3 9007199254740993"}}))
                else:dest.write_text("synthetic-votable-mock")
            def vo(p):
                return Table({"n":np.array([2],dtype=np.int64)}) if p.name=="count.xml" else field([9007199254740993,9007199254740995])
            q=root/"tmp";q.mkdir()
            with patch.object(g.raw,"get",side_effect=get) as tpf,patch.object(g.v5,"get",side_effect=ext) as cat,patch.object(g.v5,"vo",side_effect=vo):
                g.run_case(r,q,c)
            self.assertEqual(tpf.call_count,1);self.assertEqual(cat.call_count,3)
            self.assertEqual(c["official_requests"],4);self.assertEqual(c["completed_scope"],1)
            self.assertEqual(c["explicit_gaia_identity"],1);self.assertEqual(c["valid_catalog_completeness_within_cone"],1)
            self.assertEqual(c["gaia_catalog_rows"],2);self.assertEqual(c["unresolved_pm_covariance_rows"],2)
            self.assertFalse((q/"tpf.fits").exists())
            self.assertIn("SELECT COUNT(*)",cat.call_args_list[1].args[-1]["QUERY"])
            self.assertIn("ORDER BY source_id ASC",cat.call_args_list[2].args[-1]["QUERY"])
    def test_partial_redaction_and_cleanup(self):
        buf=io.StringIO();err=io.StringIO()
        def partial(rows,stats):
            stats[0].update(attempted_targets=1,official_requests=1,exact_tpf=1)
            raise RuntimeError("SECRET")
        with patch.object(sys,"argv",["source_gate_v5b.py","--live"]),patch.object(g,"run_live",side_effect=partial),contextlib.redirect_stdout(buf),contextlib.redirect_stderr(err):
            code=g.main()
        v=json.loads(buf.getvalue());self.assertEqual(code,1);self.assertEqual(v["official_requests"],1)
        self.assertIsNone(v["completed_scope"]);self.assertEqual(v["receipt_status"],"PARTIAL_LOWER_BOUNDS_OR_UNKNOWN")
        self.assertNotIn("SECRET",buf.getvalue()+err.getvalue())
        self.assertEqual(v["scientific_admission"],"NO_PHYSICAL_PHOTOMETRIC_OR_FPP_ADMISSION")
    def test_guard_rejects_non_ci_and_wrong_branch(self):
        for env in ({},{"GITHUB_REF":"refs/heads/main","GITHUB_REPOSITORY":"Xilonalpha/farafals","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push"}):
            with patch.dict(os.environ,env,clear=True):
                with self.assertRaises(g.Gate):g.live_guard()
    def test_guard_single_added_trigger_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);base=root/"research"/"calibration-prospective"/"fpp-v5b";base.mkdir(parents=True)
            p="a"*40;h="b"*40;ref="refs/heads/research-calibration-prospective"
            (base/"SHA256SUMS.txt").write_text("fixture")
            z={"synthetic_sha":p,"synthetic_run_id":1234,"synthetic_workflow_id":5678,"manifest_sha256":g.sha(base/"SHA256SUMS.txt")}
            (base/"LIVE-ONCE-V5B.json").write_text(json.dumps(z))
            trigger="research/calibration-prospective/fpp-v5b/LIVE-ONCE-V5B.json"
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
