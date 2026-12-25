"""Synthetic only: actual local RSA and ciphertext custody, no network."""
import hashlib
import os
import pathlib
import subprocess
import tempfile
import time
import unittest
from unittest.mock import patch
import aip_association_custody as c

class CustodyTest(unittest.TestCase):
    def test_pinned_public_key_preflight(self):
        public=pathlib.Path(__file__).with_name("association_public.pem")
        c.preflight(public)
        with patch.object(c,"KEY_SHA","0"*64):
            with self.assertRaises(c.CustodyError):c.preflight(public)

    def test_actual_rsa_roundtrip_and_persistence_after_later_failure(self):
        with tempfile.TemporaryDirectory() as x:
            work=pathlib.Path(x);key=work/"private.pem";public=work/"public.pem";out=work/"output";out.mkdir(mode=0o700)
            subprocess.run([c.OPENSSL,"genpkey","-algorithm","RSA","-pkeyopt","rsa_keygen_bits:4096","-out",str(key)],
                capture_output=True,check=True,timeout=45,env=c.CHILD_ENV.copy())
            subprocess.run([c.OPENSSL,"pkey","-in",str(key),"-pubout","-out",str(public)],
                capture_output=True,check=True,timeout=10,env=c.CHILD_ENV.copy())
            dr2=123456789012345678;dr3=234567890123456789;utc=int(time.time())
            args=dict(tic=c.FIXTURE_TIC,dr2=dr2,dr3=dr3,utc_start=utc,tic_lookup_response_sha="1"*64,
                aip_bridge_request_sha="2"*64,aip_bridge_response_sha="3"*64,
                prior_esa_count_sha=c.COUNT_SHA,prior_esa_full_sha=c.FULL_SHA,output_dir=out)
            real=subprocess.run
            def safe_child(*a,**kw):
                self.assertEqual(kw["env"],c.CHILD_ENV)
                self.assertNotIn("GAIA",kw["env"])
                return real(*a,**kw)
            with patch.object(c,"KEY_SHA",hashlib.sha256(public.read_bytes()).hexdigest()),patch.dict(os.environ,{"GAIA":"SYNTHETIC_TOKEN_MUST_NOT_LEAK"}),patch.object(subprocess,"run",side_effect=safe_child):
                c.preflight(public)
                info=c.seal(public,**args)
                # Subsequent simulated provider failure cannot delete or replace receipt.
                try:raise RuntimeError("SIMULATED_SOURCE_FAILURE")
                except RuntimeError:pass
                self.assertEqual(set(os.listdir(out)),{c.FILENAME})
                ciphertext=(out/c.FILENAME).read_bytes()
                self.assertEqual(len(ciphertext),512)
                self.assertEqual(info["encrypted_association_receipt_sha256"],hashlib.sha256(ciphertext).hexdigest())
                self.assertEqual(info["encrypted_association_receipt_bytes"],512)
                self.assertFalse(info["historical_esa_raw_identity_proven"])
                self.assertNotIn(str(dr3),str(info))
                with self.assertRaises(c.CustodyError):c.seal(public,**args)
                self.assertEqual((out/c.FILENAME).read_bytes(),ciphertext)
                def dec(data):
                    return subprocess.run([c.OPENSSL,"pkeyutl","-decrypt","-inkey",str(key),
                       "-pkeyopt","rsa_padding_mode:oaep","-pkeyopt","rsa_oaep_md:sha256","-pkeyopt","rsa_mgf1_md:sha256"],
                       input=data,capture_output=True,timeout=10,env=c.CHILD_ENV.copy())
                p=dec(ciphertext);self.assertEqual(p.returncode,0)
                expect=c.DOMAIN+c.RECEIPT.pack(c.FIXTURE_TIC,dr2,dr3,utc,bytes.fromhex("1"*64),
                    bytes.fromhex("2"*64),bytes.fromhex("3"*64),bytes.fromhex(c.COUNT_SHA),bytes.fromhex(c.FULL_SHA))
                self.assertEqual(p.stdout,expect)
                self.assertNotEqual(dec(bytes([ciphertext[0]^1])+ciphertext[1:]).returncode,0)

    def test_prior_identity_and_output_scope_fail_closed(self):
        public=pathlib.Path(__file__).with_name("association_public.pem")
        with tempfile.TemporaryDirectory() as x:
            work=pathlib.Path(x);out=work/"output";out.mkdir(mode=0o700)
            args=dict(tic=c.FIXTURE_TIC,dr2=123,dr3=456,utc_start=int(time.time()),tic_lookup_response_sha="1"*64,
                aip_bridge_request_sha="2"*64,aip_bridge_response_sha="3"*64,
                prior_esa_count_sha=c.COUNT_SHA,prior_esa_full_sha=c.FULL_SHA,output_dir=out)
            with patch.object(c,"encrypt",return_value=b"z"*512) as enc:
                for key,value in (("tic",1),("prior_esa_count_sha","f"*64),("dr3",0),("aip_bridge_request_sha","wrong")):
                    with self.assertRaises(c.CustodyError):c.seal(public,**dict(args,**{key:value}))
                self.assertEqual(enc.call_count,0)
                self.assertEqual(os.listdir(out),[])
                link=work/"link";link.symlink_to(out,target_is_directory=True)
                with self.assertRaises(c.CustodyError):c.seal(public,**dict(args,output_dir=link))
                self.assertEqual(os.listdir(out),[])
if __name__=="__main__":unittest.main()
