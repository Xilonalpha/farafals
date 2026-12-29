import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("audit_ci", Path(__file__).with_name("audit-ci.py"))
ci = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ci)
ROOT = "https://api.github.com/repos/example/demo/actions/runs/7/attempts/2/jobs"

class AuditCiTest(unittest.TestCase):
    def test_matrix_has_more_than_first_page(self):
        def get(url):
            if "page=2" in url:
                return {"total_count": 35, "jobs": [{"id": i} for i in range(30, 35)]}, ""
            return ({"total_count": 35, "jobs": [{"id": i} for i in range(30)]},
                    f'<{ROOT}?page=2>; rel="next"')
        self.assertEqual(list(range(35)), [r["id"] for r in ci.pages(ROOT, "jobs", get)])

    def test_incomplete_listing_or_duplicate_is_not_green(self):
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            ci.pages(ROOT, "jobs", lambda _: ({"total_count": 2, "jobs": [{"id": 8}]}, ""))
        with self.assertRaisesRegex(ValueError, "duplicate"):
            ci.pages(ROOT, "jobs", lambda _: ({"total_count": 2, "jobs": [{"id": 8}, {"id": 8}]}, ""))

    def test_rejects_cross_origin_next_link(self):
        with self.assertRaisesRegex(ValueError, "Invalid next"):
            ci.pages(ROOT, "jobs", lambda _: ({"total_count": 2, "jobs": [{"id": 8}]},
                                               '<https://other.invalid/>; rel="next"'))

    def test_attempt_pinned_and_queue_not_confused_with_failure(self):
        calls = []
        def get(url):
            calls.append(url)
            if "head_sha" in url:
                return {"total_count": 1, "workflow_runs": [{"id": 7, "name": "APK", "head_sha": "a" * 40,
                    "event": "push", "status": "queued", "run_attempt": 2}]}, ""
            return {"total_count": 1, "jobs": [{"id": 2, "name": "build", "status": "queued",
                    "run_id": 7, "run_attempt": 2, "head_sha": "a" * 40}]}, ""
        snapshot = ci.audit("example/demo", "a" * 40, get)
        self.assertIn("/attempts/2/jobs", calls[1])
        self.assertEqual({"queued": 1}, snapshot["job_counts"])
        self.assertTrue(snapshot["runs"][0]["jobs"][0]["without_observed_runner"])

    def test_job_from_another_attempt_cannot_pass(self):
        def get(url):
            if "head_sha" in url:
                return {"total_count": 1, "workflow_runs": [{"id": 7, "name": "APK", "head_sha": "a" * 40,
                    "event": "push", "status": "completed", "run_attempt": 2}]}, ""
            return {"total_count": 1, "jobs": [{"id": 2, "name": "build", "status": "completed",
                    "conclusion": "success", "run_id": 7, "run_attempt": 1, "head_sha": "a" * 40}]}, ""
        with self.assertRaisesRegex(ValueError, "exact commit and attempt"):
            ci.audit("example/demo", "a" * 40, get)


    def fixture_successful_release(self):
        return {"runs": [
            {"id": i, "attempt": 1, "path": ".github/workflows/" + path,
             "head_branch": "integration-rc123", "event": "push",
             "status": "completed", "conclusion": "success",
             "jobs": [{"name": name, "status": "completed", "conclusion": "success"}
                      for name in sorted(jobs)]}
            for i, (path, jobs) in enumerate(ci.sintesys_expected_jobs().items(), 1)
        ]}

    def test_exact_release_requires_every_configuration(self):
        snapshot = self.fixture_successful_release()
        verdict = ci.sintesys_ci_gate(snapshot)
        self.assertTrue(verdict["passed"])
        self.assertEqual((11, 65), (verdict["expected_workflows"], verdict["expected_jobs"]))
        visual = next(run for run in snapshot["runs"] if run["path"].endswith("/rc123-visual-audit.yml"))
        key = "visual (360, 35, 2.0, landscape, ro)"
        lost = next(job for job in visual["jobs"] if job["name"] == key)
        visual["jobs"].remove(lost)
        verdict = ci.sintesys_ci_gate(snapshot)
        self.assertFalse(verdict["passed"])
        self.assertEqual([key], verdict["checks"]["rc123-visual-audit.yml"]["missing_jobs"])

    def test_hunter_real_fits_requires_all_seven_apis(self):
        expected = ci.sintesys_expected_jobs()["rc123-hunter-device.yml"]
        self.assertEqual({f"verify ({api})" for api in range(30, 37)}, expected)
        snapshot = self.fixture_successful_release()
        hunter = next(run for run in snapshot["runs"] if run["path"].endswith("/rc123-hunter-device.yml"))
        hunter["jobs"] = [job for job in hunter["jobs"] if job["name"] != "verify (31)"]
        gate = ci.sintesys_ci_gate(snapshot)
        self.assertFalse(gate["passed"])
        self.assertEqual(["verify (31)"], gate["checks"]["rc123-hunter-device.yml"]["missing_jobs"])

    def test_official_spoc_archive_workflow_is_mandatory(self):
        snapshot = self.fixture_successful_release()
        snapshot["runs"] = [
            run for run in snapshot["runs"] if not run["path"].endswith("/research-spoc-dvr-bootstrap.yml")
        ]
        gate = ci.sintesys_ci_gate(snapshot)
        self.assertFalse(gate["passed"])
        self.assertEqual(["audit"], gate["checks"]["research-spoc-dvr-bootstrap.yml"]["missing_jobs"])

    def test_gaia_both_release_live_workflow_is_mandatory(self):
        snapshot = self.fixture_successful_release()
        snapshot["runs"] = [
            run for run in snapshot["runs"] if not run["path"].endswith("/gaia-live-audit.yml")
        ]
        gate = ci.sintesys_ci_gate(snapshot)
        self.assertFalse(gate["passed"])
        self.assertEqual(["gaia"], gate["checks"]["gaia-live-audit.yml"]["missing_jobs"])

    def test_queued_rerun_cannot_inherit_success_or_mix_other_branches(self):
        snapshot = self.fixture_successful_release()
        old_run = snapshot["runs"][0]
        new_run = {**old_run, "id": 99, "status": "queued", "conclusion": None,
                   "jobs": [{"name": "build", "status": "queued", "conclusion": None}]}
        irrelevant = {**old_run, "id": 100, "head_branch": "main"}
        snapshot["runs"].extend([new_run, irrelevant])
        gate = ci.sintesys_ci_gate(snapshot)
        self.assertFalse(gate["passed"])
        self.assertEqual(99, gate["checks"]["android.yml"]["run_id"])
        self.assertEqual(["build"], gate["checks"]["android.yml"]["jobs_not_succeeded"])

    def test_duplicate_or_skipped_is_not_green(self):
        snapshot = self.fixture_successful_release()
        visual = next(run for run in snapshot["runs"] if run["path"].endswith("/rc123-visual-audit.yml"))
        job = visual["jobs"][0]
        visual["jobs"].append({**job, "conclusion": "skipped"})
        gate = ci.sintesys_ci_gate(snapshot)
        self.assertFalse(gate["passed"])
        self.assertEqual([job["name"]], gate["checks"]["rc123-visual-audit.yml"]["duplicate_jobs"])


if __name__ == "__main__":
    unittest.main()
