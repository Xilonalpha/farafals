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
    def run_fixture(self, audit_exit, dirty=False, authorize_fixture=False, signed_valid=True):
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
            (root / "gradlew").write_text(
                "set -eu\n"
                'test -z "${RELEASE_STORE_FILE:-}${RELEASE_STORE_PASSWORD:-}'
                '${RELEASE_KEY_ALIAS:-}${RELEASE_KEY_PASSWORD:-}"\n'
                "touch gradle.executed\n"
                "mkdir -p app/build/outputs/bundle/release\n"
                "printf unsigned > app/build/outputs/bundle/release/app.aab\n"
            )
            verifier = root / "repair_audit/planet_hunter/verify-release-bundle.sh"
            verifier.parent.mkdir()
            verifier.write_text(
                "set -eu\n"
                'test -z "${RELEASE_STORE_FILE:-}${RELEASE_STORE_PASSWORD:-}'
                '${RELEASE_KEY_ALIAS:-}${RELEASE_KEY_PASSWORD:-}"\n'
                'test "$BUNDLE_EXPECTED_VERSION_CODE" = 72\n'
                'test -f "$1"\n'
                'if test -n "${BUNDLE_EXPECTED_UPLOAD_CERT_SHA256:-}"; then\n'
                f'  test "$BUNDLE_EXPECTED_UPLOAD_CERT_SHA256" = {FINGERPRINT.upper()}\n'
                '  test "$(cat "$1")" = signed-fixture\n'
                f"  exit {0 if signed_valid else 5}\n"
                "fi\n"
                'test "$(cat "$1")" = unsigned\n'
            )
            fixtures_bin = root / "fixture-bin"
            fixtures_bin.mkdir()
            signer = fixtures_bin / "jarsigner"
            signer.write_text(
                "#!/usr/bin/env bash\nset -eu\n"
                'test "$3" = -storepass:env && test "$4" = RELEASE_STORE_PASSWORD\n'
                'test "$5" = -keypass:env && test "$6" = RELEASE_KEY_PASSWORD\n'
                'test "$7" = -signedjar && test -f "$9"\n'
                'printf signed-fixture > "$8"\n'
                "touch signer.executed\n"
            )
            signer.chmod(0o755)
            if authorize_fixture:
                (root / "fixture-only-keystore").touch()

            subprocess.run(["git", "-C", root, "add", "."], check=True)
            subprocess.run(
                ["git", "-C", root, "-c", "user.name=CI", "-c", "user.email=ci@example.invalid",
                 "commit", "-qm", "fixture setup"], check=True,
            )
            commit = subprocess.check_output(["git", "-C", root, "rev-parse", "HEAD"], text=True).strip()
            if dirty:
                (root / "untracked").touch()
            env = dict(os.environ, FIXTURE_SHA=commit, PATH=str(fixtures_bin) + os.pathsep + os.environ["PATH"])
            for name in SIGNING:
                env[name] = "test-marker"
            env["RELEASE_STORE_FILE"] = str(root / ("fixture-only-keystore" if authorize_fixture else "intentionally-missing-keystore"))
            run = subprocess.run(
                ["bash", script, commit, "71", "72", FINGERPRINT],
                cwd=root.parent, env=env, text=True, capture_output=True,
            )
            return (
                run, (root / "audit.executed").exists(), (root / "gradle.executed").exists(),
                (root / "signer.executed").exists(), list((root / ".release-output").glob("*.aab"))
            )

    def test_waiting_or_inaccessible_ci_prevents_build(self):
        for code in (1, 2):
            with self.subTest(audit_exit=code):
                result, audit, gradle, signer, outputs = self.run_fixture(code)
                self.assertEqual(3, result.returncode, result.stderr)
                self.assertTrue(audit)
                self.assertFalse(gradle)
                self.assertFalse(signer)
                self.assertEqual([], outputs)

    def test_dirty_checkout_stops_before_audit_or_build(self):
        result, audit, gradle, signer, outputs = self.run_fixture(0, dirty=True)
        self.assertEqual(2, result.returncode)
        self.assertFalse(audit)
        self.assertFalse(gradle)
        self.assertFalse(signer)
        self.assertEqual([], outputs)

    def test_green_ci_does_not_bypass_authorized_keystore(self):
        result, audit, gradle, signer, outputs = self.run_fixture(0)
        self.assertEqual(1, result.returncode)
        self.assertTrue(audit)
        self.assertFalse(gradle)
        self.assertFalse(signer)
        self.assertEqual([], outputs)

    def test_correct_fingerprint_fixture_publishes_only_after_verification(self):
        result, audit, gradle, signer, outputs = self.run_fixture(0, authorize_fixture=True)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertTrue(audit and gradle and signer)
        self.assertEqual(1, len(outputs))
        self.assertTrue(outputs[0].name.endswith("-v72.aab"))

    def test_rejected_signed_fixture_never_publishes_a_bundle(self):
        result, audit, gradle, signer, outputs = self.run_fixture(
            0, authorize_fixture=True, signed_valid=False
        )
        self.assertEqual(5, result.returncode, result.stderr)
        self.assertTrue(audit and gradle and signer)
        self.assertEqual([], outputs)


if __name__ == "__main__":
    unittest.main()
