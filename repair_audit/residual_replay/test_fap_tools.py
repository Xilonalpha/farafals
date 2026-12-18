import unittest
import tempfile
from pathlib import Path
from summarize_fap_trace import summarize
from null_diagnostics import diagnostics
from null_population import select, tic_number

class AuditTests(unittest.TestCase):
    def test_tic_prefix_in_archive(self):
        self.assertEqual(tic_number("TIC 425206121"),425206121)
        self.assertEqual(tic_number("tic00012"),12)
        for value in ("TIC", "TIC 1.0", "33 TIC", None):
            with self.assertRaises(ValueError):
                tic_number(value)

    def test_uncensored_and_missing(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"trace.tsv"
            p.write_text("a.fits\t1\tNO_SIGNIFICANT_TRANSIT\t2.1\t0.01\tfalse\n"
                         "b.fits\t1\tINVALID_CADENCES\tNA\tNA\tfalse\n")
            r=summarize(p)
            self.assertEqual(r["complete_products"],1)
            self.assertEqual(r["observations"][0]["max_sde"],2.1)
            self.assertIsNone(r["observations"][1]["max_sde"])
            self.assertFalse(r["calibrated_fap"])
    def test_duplicate_trial(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"trace.tsv"
            p.write_text("a.fits\t1\tNO_SIGNIFICANT_TRANSIT\t2\t0.01\tfalse\n"*2)
            with self.assertRaises(ValueError): summarize(p)
    def test_gap(self):
        t=[i/48+(2 if i>=64 else 0) for i in range(128)]
        r=diagnostics(t,[(-1)**i*0.001 for i in range(128)])
        self.assertEqual(r["segments"],2)
        self.assertEqual(r["lag_diagnostics"][0]["pairs"],126)
        self.assertAlmostEqual(r["lag_diagnostics"][0]["correlation"],-1)
    def test_invalid_noise(self):
        with self.assertRaises(ValueError): diagnostics(list(range(50)),[0.0]*50)
    def test_disjoint_targets(self):
        rows=[dict(tic_id=i,file=f"tess-{i}-{s}.fits",sha256="a"*64,sector=s,
                   review_status="NO_KNOWN_TRANSIT_OR_ECLIPSE_AFTER_REVIEW",
                   review_reference="synthetic unit test only")
              for i in range(1,51) for s in (1,2)]
        r=select(rows,{"1"})
        a,b=({x["tic_id"] for x in r[k]} for k in ("development","validation"))
        self.assertFalse(a&b)
        self.assertEqual(a|b,set(range(2,51)))
    def test_no_catalog_only_labels(self):
        with self.assertRaises(ValueError):
            select([dict(tic_id=2,review_status="CATALOG_ABSENT")],set())

if __name__=="__main__":
    unittest.main()
