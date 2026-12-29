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

class SemanticReceiptTest(unittest.TestCase):
    def test_scoped_byte_pin_is_not_transferred_after_edit(self):
        import csv
        import hashlib
        from inventory import read_semantic_receipts
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            name = "app/src/main/java/A.kt"
            src = root / name
            src.parent.mkdir(parents=True)
            data = b"const val COUNT = 7\n"
            src.write_bytes(data)
            (root / "proof.md").write_text("The bounded count was checked, not all behavior.")
            ledger = root / "scoped.tsv"
            ledger.write_text("file\tsha256\tinvariant_checked\tevidence\tunresolved\n"
                              + f"{name}\t{hashlib.sha256(data).hexdigest()}\tCount only\tproof.md\tOther paths\n")
            receipts = read_semantic_receipts(root, ledger)
            output = root / "out"
            for byte_string, expect in [(data, "SCOPED_REVIEW_EXACT_BYTES"),
                                        (data.replace(b"7", b"8"), "STALE_REVIEW_NOT_CURRENT")]:
                src.write_bytes(byte_string)
                manifest = scan(root, output)
                (output / "reviewed-limits.tsv").write_text("file\tregister\n")
                file_review_index(manifest, output, receipts)
                with (output / "file-review-index.tsv").open() as f:
                    [r] = csv.DictReader(f, delimiter="\t")
                self.assertEqual(expect, r["semantic_state"])
                self.assertEqual("Count only" if byte_string == data else "", r["invariant_checked"])


if __name__ == "__main__":
    unittest.main()
