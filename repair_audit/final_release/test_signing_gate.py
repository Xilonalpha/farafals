import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

SOURCE = Path(__file__).with_name("prepare-signed-aab.sh")
FINGERPRINT = "b" * 64
SIGNING = (
    "RELEASE_STORE_FILE", "RELEASE_STORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD"
)


class SigningGateTest(unittest.TestCase):
    def run_fixture(self, audit_exit, dirty=False):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            script = root / "repair_audit/final_release/prepare-signed-aab.sh"
            script.parent.mkdir(parents=True)
            shutil.copyfile(SOURCE, script)
            audit = script.with_name("audit-ci.py")
            audit.write_text(
                "import os,sys,pathlib\n"
                f"assert all(k not in os.environ for k in {SIGNING!r})\n"
                "assert sys.argv[1:] == ['--require-sintesys-matrix', os.environ['FIXTURE_SHA']]\n"
                "pathlib.Path('audit.executed').touch()\n"
                f"sys.exit({audit_exit})\n"
            )
            subprocess.run(["git", "init", "-q", root], check=True)
            (root / "gradlew").write_text("touch gradle.executed\nexit 99\n")
            subprocess.run(["git", "-C", root, "add", "."], check=True)
            subprocess.run(
                ["git", "-C", root, "-c", "user.name=CI", "-c", "user.email=ci@example.invalid",
                 "commit", "-qm", "fixture setup"], check=True,
            )
            commit = subprocess.check_output(["git", "-C", root, "rev-parse", "HEAD"], text=True).strip()
            if dirty:
                (root / "untracked").touch()
            env = dict(os.environ, FIXTURE_SHA=commit)
            for name in SIGNING:
                env[name] = "test-marker"
            env["RELEASE_STORE_FILE"] = str(root / "intentionally-missing-keystore")
            run = subprocess.run(
                ["bash", script, commit, "71", "72", FINGERPRINT],
                cwd=root.parent, env=env, text=True, capture_output=True,
            )
            return run, (root / "audit.executed").exists(), (root / "gradle.executed").exists()

    def test_waiting_or_inaccessible_ci_prevents_build(self):
        for code in (1, 2):
            with self.subTest(audit_exit=code):
                result, audit, gradle = self.run_fixture(code)
                self.assertEqual(3, result.returncode, result.stderr)
                self.assertTrue(audit)
                self.assertFalse(gradle)

    def test_dirty_checkout_stops_before_audit_or_build(self):
        result, audit, gradle = self.run_fixture(0, dirty=True)
        self.assertEqual(2, result.returncode)
        self.assertFalse(audit)
        self.assertFalse(gradle)

    def test_green_ci_does_not_bypass_authorized_keystore(self):
        result, audit, gradle = self.run_fixture(0)
        self.assertEqual(1, result.returncode)
        self.assertTrue(audit)
        self.assertFalse(gradle)


if __name__ == "__main__":
    unittest.main()
