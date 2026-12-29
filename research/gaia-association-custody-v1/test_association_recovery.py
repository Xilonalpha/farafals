import datetime,hashlib,json,os,pathlib,tempfile,unittest,urllib.parse
from unittest.mock import patch
import association_recovery as r
import public_gaia_proof as g
import subprocess,base64
from test_public_gaia_proof import D,E,F,as_xml,bridge,source,schema_field

def exofop(dr2=D,dr3=E,num=1):
    return json.dumps({"status":"OK","num":num,"TIC":str(g.TIC),"GaiaDR2":str(dr2),"GaiaDR3":str(dr3)}).encode()

def original_hashes(dr2):
    # Independent reproduction of archived count/full bridge query text.
    base=f" FROM gaiadr2.gaia_source AS d LEFT OUTER JOIN gaiadr3.dr2_neighbourhood AS n ON n.dr2_source_id=d.source_id WHERE d.source_id={dr2}"
    count="SELECT d.source_id AS dr2_source_id,COUNT(n.dr3_source_id) AS candidate_count"+base+" GROUP BY d.source_id"
    full=("SELECT d.source_id AS dr2_source_id,n.dr3_source_id,n.angular_distance,n.magnitude_difference,n.proper_motion_propagation,"
          "d.ra AS dr2_ra,d.dec AS dr2_dec,d.ref_epoch AS dr2_ref_epoch,d.phot_g_mean_mag AS dr2_phot_g_mean_mag"+base)
    def digest(q):
        return hashlib.sha256(urllib.parse.urlencode([("REQUEST","doQuery"),("LANG","ADQL"),("FORMAT","votable"),("MAXREC","2"),("QUERY",q)]).encode("ascii")).hexdigest()
    return digest(count),digest(full)

def bridge_bytes(k=E):
    fields=[schema_field(n,{"dr2_ra":"ra","dr2_dec":"dec","dr2_ref_epoch":"ref_epoch","dr2_phot_g_mean_mag":"phot_g_mean_mag"}.get(n,n)) for n in g.BRIDGE_NAMES]
    return as_xml([bridge(k)],fields)

class AssociationTest(unittest.TestCase):
    def test_strict_exofop_exact_aliases_and_prior_form_hash(self):
        self.assertEqual(r.exofop_ids(exofop()),(D,E))
        with self.assertRaises(r.Gate):r.exofop_ids(exofop(num=2))
        bad=json.loads(exofop());bad["GaiaDR2"]=D
        with self.assertRaises(r.Gate):r.exofop_ids(json.dumps(bad).encode())
        bad=json.loads(exofop());bad["TIC"]="1"
        with self.assertRaises(r.Gate):r.exofop_ids(json.dumps(bad).encode())
        a,b=original_hashes(D)
        with patch.object(r,"COUNT_SHA",a),patch.object(r,"BRIDGE_SHA",b):
            p=r.exact_bridge_params(D)
            self.assertEqual(hashlib.sha256(urllib.parse.urlencode(p).encode("ascii")).hexdigest(),b)
            with self.assertRaises(r.Gate):r.exact_bridge_params(D+1)

    def test_no_calls_before_cooldown(self):
        c=r.counters()
        with patch.object(r,"transport") as get,patch.object(g,"post") as post:
            with self.assertRaises(r.Gate):r.conduct(c,1.,None,r.NOT_BEFORE)
            self.assertEqual(get.call_count,0);self.assertEqual(post.call_count,0)

    def test_actual_oaep_roundtrip_and_two_call_recovery(self):
        with tempfile.TemporaryDirectory() as x:
            private=pathlib.Path(x)/"private.pem";public=pathlib.Path(x)/"public.pem"
            subprocess.run([r.OPENSSL,"genpkey","-algorithm","RSA","-pkeyopt","rsa_keygen_bits:4096","-out",str(private)],capture_output=True,check=True,timeout=45)
            subprocess.run([r.OPENSSL,"pkey","-in",str(private),"-pubout","-out",str(public)],capture_output=True,check=True,timeout=10)
            def decrypt(cipher):
                return subprocess.run([r.OPENSSL,"pkeyutl","-decrypt","-inkey",str(private),
                  "-pkeyopt","rsa_padding_mode:oaep","-pkeyopt","rsa_oaep_md:sha256","-pkeyopt","rsa_mgf1_md:sha256"],
                  input=cipher,capture_output=True,timeout=10)
            a,b=original_hashes(D);raw=bridge_bytes();now=r.NOT_BEFORE+datetime.timedelta(seconds=1)
            for prior_equal in (True,False):
                old=hashlib.sha256(raw).hexdigest() if prior_equal else "f"*64
                c=r.counters()
                with patch.object(r,"COUNT_SHA",a),patch.object(r,"BRIDGE_SHA",b),patch.object(r,"BRIDGE_RESPONSE_SHA",old),patch.object(r,"transport",return_value=exofop()) as get,patch.object(g,"post",return_value=raw) as post:
                    r.conduct(c,100.,public,now)
                self.assertEqual(get.call_count,1);self.assertEqual(post.call_count,1)
                self.assertEqual(post.call_args.args[0],g.ESA);self.assertEqual(post.call_args.args[1]["MAXREC"],"2")
                self.assertEqual(c["outcome"],"ASSOCIATION_VERIFIED_ENCRYPTED_RECEIPT")
                self.assertEqual(c["previous_raw_candidate_identity_proven"],prior_equal)
                self.assertEqual(c["previous_bridge_response_bytes_equal"],prior_equal)
                self.assertEqual(c["cds_source_queries"],0);self.assertEqual(c["esa_source_rows_requested"],0)
                self.assertFalse(c["source_exclusivity_proven"]);self.assertIsNone(c["fap"]);self.assertIsNone(c["fpp"]);self.assertIsNone(c["nfpp"])
                ciphertext=base64.b64decode(c["encrypted_association_receipt_b64"],validate=True)
                self.assertEqual(len(ciphertext),512)
                self.assertEqual(hashlib.sha256(ciphertext).hexdigest(),c["encrypted_association_receipt_sha256"])
                result=decrypt(ciphertext);self.assertEqual(result.returncode,0)
                self.assertEqual(result.stdout,r.DOMAIN+r.RECEIPT.pack(g.TIC,D,E,int(now.timestamp()),int(prior_equal),
                    hashlib.sha256(exofop()).digest(),hashlib.sha256(raw).digest(),bytes.fromhex(a),bytes.fromhex(b),bytes.fromhex(old)))
                damaged=bytes([ciphertext[0]^1])+ciphertext[1:]
                self.assertNotEqual(decrypt(damaged).returncode,0)
                self.assertNotIn(str(E),json.dumps(c))
                with self.assertRaises(r.Gate):r.encrypt_receipt(public,b"short")
            with self.assertRaises(r.Gate):r.encrypt_receipt(private.parent/"missing.pem",r.DOMAIN+bytes(r.RECEIPT.size))

    def test_disagreement_and_rate_limit_no_encrypted_receipt(self):
        a,b=original_hashes(D);now=r.NOT_BEFORE+datetime.timedelta(seconds=1)
        for raw,error in ((bridge_bytes(F),"BRIDGE_EXOFOP_DISAGREEMENT"),(g.Gate("RATE_LIMIT"),"RATE_LIMIT")):
            c=r.counters()
            with patch.object(r,"COUNT_SHA",a),patch.object(r,"BRIDGE_SHA",b),patch.object(r,"transport",return_value=exofop()) as get,patch.object(g,"post",side_effect=raw if isinstance(raw,Exception) else None,return_value=None if isinstance(raw,Exception) else raw) as post,patch.object(r,"encrypt_receipt") as enc:
                with self.assertRaises((r.Gate,g.Gate)) as e:r.conduct(c,100.,None,now)
            self.assertEqual(e.exception.code,error);self.assertEqual(get.call_count,1);self.assertEqual(post.call_count,1);self.assertEqual(enc.call_count,0)
            self.assertIsNone(c["encrypted_association_receipt_b64"])

    def test_pinned_public_key_and_marker_guard(self):
        self.assertTrue(r.public_key().is_file())
        with patch.object(r,"KEY_SHA","0"*64):
            with self.assertRaises(r.Gate):r.public_key()
        with tempfile.TemporaryDirectory() as x:
            root=pathlib.Path(x);base=root/"research"/"gaia-association-custody-v1";base.mkdir(parents=True)
            manifest=base/"SHA256SUMS.txt";manifest.write_text("synthetic")
            parent="a"*40;head="b"*40
            marker=base/"LIVE-ONCE-ASSOCIATION.json";z={"synthetic_sha":parent,"synthetic_run_id":1,
                "synthetic_workflow_id":2,"manifest_sha256":hashlib.sha256(manifest.read_bytes()).hexdigest()}
            marker.write_text(json.dumps(z))
            event=root/"event.json";event.write_text(json.dumps({"before":parent,"after":head,"ref":"refs/heads/research-calibration-prospective","forced":False,"commits":[{"id":head}]}))
            env={"GITHUB_REF":"refs/heads/research-calibration-prospective","GITHUB_REPOSITORY":"Xilonalpha/farafals",
                "GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push","GITHUB_SHA":head,"GITHUB_EVENT_PATH":str(event)}
            delta=("A\t"+str(marker.relative_to(root))+"\n").encode()
            def git(*args):
                if args[0]=="rev-parse":return (head+"\n").encode()
                if args[0]=="cat-file":return ("tree "+("f"*40)+"\nparent "+parent+"\n\nx").encode()
                if args[0]=="diff":return delta
                raise AssertionError("unexpected git")
            with patch.dict(os.environ,env,clear=True),patch.object(r,"BASE",base),patch.object(r,"ROOT",root),patch.object(r,"git",side_effect=git):
                self.assertEqual(r.live_guard()["synthetic_sha"],parent)
                delta+=b"M\tother\n"
                with self.assertRaises(r.Gate):r.live_guard()
if __name__=="__main__":unittest.main()
