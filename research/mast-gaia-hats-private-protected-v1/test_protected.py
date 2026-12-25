import os,pathlib,sqlite3,sys,tempfile,unittest,unittest.mock as mock
import protected as p
class T(unittest.TestCase):
    def test_exact_input_and_commitment(self):
        # 284 artificial 19-digit IDs; no real roster or data.
        raw="".join(str(1000000000000000000+i)+"\n" for i in range(284)).encode()
        s=p.base64.b64encode(raw).decode()
        self.assertEqual(p.read_roster(s,p.sha(raw)),raw)
        for a,b in [(s,p.sha(raw+b"x")),(s+"\n",p.sha(raw))]:
            with self.assertRaises(ValueError):p.read_roster(a,b)
    def test_actual_authenticated_envelope_and_checkpoint(self):
        with tempfile.TemporaryDirectory() as td:
            w=pathlib.Path(td);key=w/"key.pem";cert=w/"cert.pem"
            p.openssl("req","-x509","-newkey","rsa:4096","-nodes","-subj","/CN=synthetic","-days","1","-keyout",str(key),"-out",str(cert))
            p.cert_check(cert,p.sha(cert.read_bytes()))
            sentinel=b"SYNTHETIC_PRIVATE_SENTINEL_001";plain=w/"payload";plain.write_bytes(sentinel)
            dest=w/"sealed.cms";p.encrypt(plain,dest,cert)
            encrypted=dest.read_bytes();self.assertNotIn(sentinel,encrypted)
            got=p.openssl("cms","-decrypt","-binary","-inform","DER","-in",str(dest),"-recip",str(cert),"-inkey",str(key))
            self.assertEqual(got,sentinel)
            bad=w/"bad.cms";bad.write_bytes(encrypted[:-1]+bytes([encrypted[-1]^1]))
            with self.assertRaises(ValueError):p.openssl("cms","-decrypt","-binary","-inform","DER","-in",str(bad),"-recip",str(cert),"-inkey",str(key))
            os.chmod(w,0o700);os.umask(0o077)
            j=p.SealedJournal(w/"db.sqlite",["test","test"],100,10,cert,dest)
            j.reserve(7);j.put("synthetic",{"sentinel":sentinel.decode()});j.db.close()
            self.assertNotIn(sentinel,dest.read_bytes())
            snap=w/"decrypted.sqlite";snap.write_bytes(p.openssl("cms","-decrypt","-binary","-inform","DER","-in",str(dest),"-recip",str(cert),"-inkey",str(key)))
            db=sqlite3.connect(snap);self.assertEqual(db.execute("select v from meta where k='bytes'").fetchone()[0],"7")
            self.assertIn(sentinel.decode(),db.execute("select payload from units where k='synthetic'").fetchone()[0]);db.close()
            self.assertFalse((w/"snapshot.sqlite").exists())
    def test_preimport_env_detach(self):
        with mock.patch.dict(os.environ,{"HATS_ROSTER_B64":"PRIVATE_CANARY","GAIA":"PRIVATE_CANARY","GH_TOKEN":"PRIVATE_CANARY","RUNNER_TEMP":"/tmp"},clear=True):
            context,secret=p.detach_environment();self.assertEqual(context["RUNNER_TEMP"],"/tmp");self.assertEqual(secret[0],"PRIVATE_CANARY")
            self.assertEqual(dict(os.environ),p.SAFE_ENV)
    def test_subprocess_env_isolated(self):
        class R:returncode=0;stdout=b""
        with mock.patch.dict(os.environ,{"HATS_ROSTER_B64":"PRIVATE_CANARY","GAIA":"PRIVATE_CANARY","GH_TOKEN":"PRIVATE_CANARY"}):
            with mock.patch.object(p.subprocess,"run",return_value=R()) as call:
                p.openssl("version");self.assertEqual(call.call_args.kwargs["env"],p.SAFE_ENV);self.assertNotIn("PRIVATE_CANARY",str(call.call_args))
if __name__=="__main__":
    def audit(event,args):
        if event.startswith("socket.") or event.startswith(("os.exec","os.spawn","os.system")):raise RuntimeError("NO_NETWORK")
        if event=="subprocess.Popen" and args[0]!=p.OPENSSL:raise RuntimeError("NO_PROCESS")
    sys.addaudithook(audit);unittest.main()
