"""Previously observed official TLS chain, not a bypass or simulated observation."""
import datetime
import hashlib
from pathlib import Path
import ssl
import subprocess
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"
CA = RES / "raw/stsci_sslcom_rsa_root_2022.pem"
SAVED = Path(__file__).resolve().parent / "stsci_tls_evidence"
ANDROID = "{http://schemas.android.com/apk/res/android}"
EXPECTED = "8faf7d2e2cb4709bb8e0b33666bf75a5dd45b5de480f8ea8d4bfe6bebc17f2ed"


class StsciTlsCompatibility(unittest.TestCase):
    def test_exact_public_root_and_host_only_configuration(self):
        self.assertEqual(hashlib.sha256(ssl.PEM_cert_to_DER_cert(CA.read_text())).hexdigest(), EXPECTED)
        manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
        self.assertEqual(manifest.find("application").get(ANDROID + "networkSecurityConfig"),
                         "@xml/network_security_config")
        base = ET.parse(RES / "xml/network_security_config.xml").getroot()
        new = ET.parse(RES / "xml-v34/network_security_config.xml").getroot()
        for config in (base, new):
            self.assertEqual(config.find("base-config").get("cleartextTrafficPermitted"), "false")
            self.assertEqual([x.get("src") for x in config.findall("base-config/trust-anchors/certificates")],
                             ["system"])
            self.assertFalse(config.findall("debug-overrides"))
        self.assertEqual(len(base.findall("domain-config")), 1)
        domain = base.find("domain-config")
        self.assertEqual(domain.get("cleartextTrafficPermitted"), "false")
        self.assertEqual(domain.find("domain").text, "archive.stsci.edu")
        self.assertEqual(domain.find("domain").get("includeSubdomains"), "false")
        self.assertEqual([x.get("src") for x in domain.findall("trust-anchors/certificates")],
                         ["system", "@raw/stsci_sslcom_rsa_root_2022"])
        self.assertFalse(new.findall("domain-config"))

    def verify_chain(self, host, dt):
        t = str(int(datetime.datetime.fromisoformat(dt).timestamp()))
        return subprocess.run(["openssl", "verify", "-attime", t, "-purpose", "sslserver",
                               "-verify_hostname", host, "-CAfile", str(CA), "-untrusted",
                               str(SAVED / "host-chain-1.pem"), str(SAVED / "host-chain-0.pem")],
                              capture_output=True, text=True)

    def test_official_chain_positive_and_hostname_expiry_negative(self):
        self.assertEqual(self.verify_chain("archive.stsci.edu", "2026-12-22T11:01:26+00:00").returncode, 0)
        self.assertNotEqual(self.verify_chain("unrelated.example", "2026-12-22T11:01:26+00:00").returncode, 0)
        self.assertNotEqual(self.verify_chain("archive.stsci.edu", "2028-01-01T00:00:00+00:00").returncode, 0)


if __name__ == "__main__":
    unittest.main()
