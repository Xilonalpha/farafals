import tempfile,unittest,os,json
from pathlib import Path
from unittest.mock import patch
import numpy as np
from astropy.io import fits
import prf_gate as g
R={"camera":4,"ccd":3,"row":1536,"col":1580}
def model(path,edit=None,checksum=True):
    p=fits.PrimaryHDU(np.ones((117,117),dtype=np.float32))
    u=fits.ImageHDU(np.full((117,117),.1,dtype=np.float32))
    for k,v in {"WCSNAMEP":"PHYSICAL","WCSAXESP":2,"CTYPE1P":"RAWX","CTYPE2P":"RAWY","CUNIT1P":"PIXEL","CUNIT2P":"PIXEL",
                "CRPIX1P":59.0,"CRPIX2P":59.0,"CRVAL1P":1580.0,"CRVAL2P":1536.0,
                "CDELT1P":1/9,"CDELT2P":1/9,"CAMERA":4,"CCD":3}.items():p.header[k]=v
    if edit:edit(p,u)
    fits.HDUList([p,u]).writeto(path,checksum=checksum)
class Fixture(unittest.TestCase):
    def call(self,edit=None,checksum=True):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic-prf.fits";model(p,edit,checksum);return g.audit(p,R)
    def reject(self,edit,code,checksum=True):
        with self.assertRaises((g.Gate,g.raw.Gate)) as e:self.call(edit,checksum)
        self.assertEqual(e.exception.code,code)
    def test_exact_interleaving_and_uncertainty(self):
        r=self.call()
        self.assertEqual(r["model"].shape,(81,13,13))
        self.assertEqual(r["uncertainty"].shape,(81,13,13))
        self.assertEqual(r["check_pass"],2)
        self.assertEqual(r["data_pass"],2)
        arr=np.arange(117*117).reshape(117,117)
        x=g.phases(arr);self.assertEqual(x[80,12,12],arr[116,116])
        self.assertEqual(x[0,0,0],arr[0,0])
    def test_missing_declaration_separate(self):
        r=self.call(checksum=False)
        self.assertEqual(r["check_pass"],0);self.assertEqual(r["check_missing"],2)
        self.assertEqual(r["data_pass"],0);self.assertEqual(r["data_missing"],2)
    def test_grid_identity_and_competing_matrix(self):
        for k,v in (("CAMERA",3),("CCD",2),("CRVAL1P",1581.0),("CDELT2P",.1),("CDELT2P",.11),("PC1_2P",.1),("CTYPE1P","RA---TAN")):
            with self.subTest(hdu="primary",key=k,value=v):
                self.reject(lambda p,u:p.header.__setitem__(k,v),"HEADER_IDENTITY")
        self.assertEqual(self.call(lambda p,u:p.header.__setitem__("CDELT2P",.111))["check_pass"],2)
        for k,v in (("CRVAL1P",1581.0),("CDELT2P",.1),("CTYPE1P","RAWX"),("WCSAXESP",2)):
            with self.subTest(hdu="uncertainty",key=k,value=v):
                self.reject(lambda p,u:u.header.__setitem__(k,v),"HEADER_IDENTITY")
        def full_uncertainty(p,u):
            for k in g.PHYSICAL_KEYS:
                if k in p.header:u.header[k]=p.header[k]
        self.assertEqual(self.call(full_uncertainty)["check_pass"],2)
        def conflicting_uncertainty(p,u):
            full_uncertainty(p,u);u.header["CRVAL1P"]=1581.0
        self.reject(conflicting_uncertainty,"HEADER_IDENTITY")
    def test_layout_and_data(self):
        self.reject(lambda p,u:setattr(u,"data",np.ones((116,117),dtype=np.float32)),"LAYOUT")
        self.reject(lambda p,u:p.data.__setitem__((0,0),-1),"MODEL_DATA")
        self.reject(lambda p,u:u.data.__setitem__((0,0),np.nan),"UNCERTAINTY_DATA")
        self.reject(lambda p,u:p.data.__setitem__((slice(0,None,9),slice(0,None,9)),0),"MODEL_DATA")
    def test_corrupted_declared_checksum(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic-prf.fits";model(p)
            b=bytearray(p.read_bytes());b[-1]^=1;p.write_bytes(b)
            with self.assertRaises(g.Gate) as e:g.audit(p,R)
            self.assertEqual(e.exception.code,"DECLARED_INTEGRITY")
    def test_midpoint_grid_only(self):
        a=np.ones((81,13,13));r=g.validate_model_midpoint([a,2*a,3*a,4*a])
        self.assertTrue(np.all(r==2.5))
    def test_manifest(self):
        rows=json.loads((g.BASE/"manifest.json").read_text());g.validate_manifest(rows)
        rows[0]["url"]+="?wrong"
        with self.assertRaises(g.Gate):g.validate_manifest(rows)
    def test_non_ci_guard(self):
        with patch.dict(os.environ,{},clear=True):
            with self.assertRaises(g.Gate):g.live_guard()
    def test_guard_single_added_trigger_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);base=root/"research"/"calibration-prospective"/"prf-model-v1";base.mkdir(parents=True)
            p="a"*40;h="b"*40;ref="refs/heads/research-calibration-prospective"
            (base/"SHA256SUMS.txt").write_text("fixture")
            z={"synthetic_sha":p,"synthetic_run_id":1234,"synthetic_workflow_id":5678,"manifest_sha256":g.sha(base/"SHA256SUMS.txt")}
            (base/"LIVE-ONCE-PRF-MODEL.json").write_text(json.dumps(z))
            trigger="research/calibration-prospective/prf-model-v1/LIVE-ONCE-PRF-MODEL.json"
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
