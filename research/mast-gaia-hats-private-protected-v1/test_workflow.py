"""Regression: the reviewed synthetic and future protected preflights cannot diverge."""
import hashlib,pathlib,sys,unittest
import yaml
D=pathlib.Path("research/mast-gaia-hats-private-protected-v1")
W=pathlib.Path(".github/workflows/research-mast-gaia-hats-private-protected-v1.yml")
VAR="HATS_MANIFEST_SHA256"
class Unique(yaml.BaseLoader):
    def construct_mapping(self,node,deep=False):
        result={}
        for k,v in node.value:
            key=self.construct_object(k,deep=deep)
            if not isinstance(key,str) or key in result:raise ValueError("DUPLICATE_WORKFLOW_KEY")
            result[key]=self.construct_object(v,deep=deep)
        return result
class T(unittest.TestCase):
    def test_exact_common_preflight_and_manifest(self):
        raw=W.read_text()
        y=yaml.load(raw,Loader=Unique)
        expected=hashlib.sha256((D/"SHA256SUMS.txt").read_bytes()).hexdigest()
        self.assertEqual(y["env"],{VAR:expected})
        jobs=y["jobs"];self.assertEqual(set(jobs),{"prepare","secure-live"})
        p,l=jobs["prepare"],jobs["secure-live"]
        self.assertEqual(p["runs-on"],l["runs-on"])
        self.assertEqual(p["steps"][:3],l["steps"][:3])
        self.assertEqual(p["steps"][2],{"name":"Pinned source and runtime","run":"bash research/mast-gaia-hats-private-protected-v1/preflight.sh"})
        self.assertEqual(raw.count(VAR),1) # one workflow-level digest; no override
        self.assertEqual(raw.count(expected),1)
        self.assertNotIn("8fb5e9c0e584605793bb5515d9032524b45f7e7755a88b95172d491222e18a87",raw)
        self.assertEqual(y["permissions"],{"contents":"read","actions":"read"})
        self.assertNotIn("environment",p)
        self.assertEqual(l["environment"],"mast-hats-private-research")
        self.assertEqual(l["needs"],"prepare")
        self.assertIn("needs.prepare.outputs.live == 'true'",l["if"])
        self.assertEqual(raw.count("secrets.HATS_"),3)
        self.assertEqual(sum("secrets." in str(s) for s in p["steps"]),0)
        self.assertEqual(set(l["steps"][3]["env"]),{"HATS_ROSTER_B64","HATS_ROSTER_SHA256","HATS_RECIPIENT_CERT_PEM"})
    def test_no_live_marker_in_synthetic(self):
        self.assertFalse((D/"LIVE-ONCE.json").exists())
if __name__=="__main__":
    def audit(event,args):
        if event.startswith(("socket.","subprocess.","os.exec","os.spawn","os.system")):raise RuntimeError("NO_IO")
    sys.addaudithook(audit);unittest.main()
