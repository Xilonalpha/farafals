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
            return {"total_count": 1, "jobs": [{"id": 2, "name": "build", "status": "queued"}]}, ""
        snapshot = ci.audit("example/demo", "a" * 40, get)
        self.assertIn("/attempts/2/jobs", calls[1])
        self.assertEqual({"queued": 1}, snapshot["job_counts"])
        self.assertTrue(snapshot["runs"][0]["jobs"][0]["without_observed_runner"])

if __name__ == "__main__":
    unittest.main()
