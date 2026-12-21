import csv
import tempfile
import unittest
from pathlib import Path
from inventory import file_review_index, scan


class InventoryTest(unittest.TestCase):
    def test_scans_every_kotlin_source_and_pins_exact_lines(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            src = root / "app/src/main/java/example"
            src.mkdir(parents=True)
            (src / "A.kt").write_text(
                '// take(999) is a comment\nconst val LIMIT = 80\n'
                'val q = "SELECT * FROM target LIMIT 5 // literal"\n'
                'val kept = rows.take(16)\n/* withTimeout(1) */\n',
                encoding="utf-8",
            )
            (src / "B.kt").write_text("package example\n", encoding="utf-8")
            output = root / "out"
            manifest = scan(root, output)
            self.assertEqual(2, manifest["files"])
            with (output / "source-candidates.tsv").open(encoding="utf-8") as handle:
                rows = list(csv.DictReader(handle, dialect="excel-tab"))
            self.assertEqual(["2", "3", "4"], [r["line"] for r in rows])
            self.assertIn("LIMIT 5", rows[1]["excerpt"])
            self.assertTrue(all(r["review_state"] == "MACHINE_CANDIDATE_NOT_REVIEWED" for r in rows))
            self.assertEqual(0, manifest["file_manifest"][1]["candidate_lines"])
            with (output / "reviewed-limits.tsv").open("w", encoding="utf-8") as handle:
                handle.write("register\tfile\nmanual.tsv\tapp/src/main/java/example/A.kt\n")
            file_review_index(manifest, output)
            with (output / "file-review-index.tsv").open(encoding="utf-8") as handle:
                coverage = list(csv.DictReader(handle, dialect="excel-tab"))
            self.assertEqual(["REVIEWED_FINDINGS_ONLY", "SOURCE_INVENTORY_ONLY"],
                             [row["state"] for row in coverage])


if __name__ == "__main__":
    unittest.main()
