import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location(
    "sector_index", Path(__file__).with_name("audit-tess-sector-index.py"))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class ArchivePageTests(unittest.TestCase):
    def test_exact_lc_links_nonchronological_labels_and_host_guard(self):
        path = "/missions/tess/download_scripts/sector/tesscurl_sector_"
        raw = f"""
            <a href="{path}1751_lc.sh">special campaign</a>
            <a href="{path}101_lc.sh">ordinal sector</a>
            <a href="{path}101_lc.sh">duplicate</a>
            <a href="{path}101_fast-lc.sh">fast</a>
            <a href="https://other.invalid{path}102_lc.sh">untrusted domain</a>
            <a href="{path}103_dv.sh">not a light-curve release</a>
            <a href="{path}104_lc.sh?fake=1">unexpected variant</a>
        """.encode()
        report = module.inventory(raw)
        self.assertEqual(report["sectorCount"], 2)
        self.assertEqual(set(report["notInBundled1Through100"]), {101, 1751})
        self.assertIn("not FITS availability", report["snapshotScope"])
        self.assertEqual([(101, 20), (101, 120), (1751, 120)],
                         [(row["sector"], row["cadenceSeconds"]) for row in report["cadenceProducts"]])
        self.assertNotIn("chronologicalOrder", report)

    def test_schema_drift_is_an_error_not_an_empty_census(self):
        with self.assertRaises(ValueError):
            module.inventory(b"<p>new archive page</p>")


if __name__ == "__main__":
    unittest.main()
