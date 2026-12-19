import json
from pathlib import Path
import tempfile
import unittest

from fap_cohort_bundle import prior_tics
from fap_method_pilot import MODES, validate
from fap_pilot_roster import SPLITS, select

class MethodProbeTests(unittest.TestCase):
    def test_fixed_tic_and_sector_separation(self):
        with tempfile.TemporaryDirectory() as td:
            p=Path(td)
            seen=set()
            for group in SPLITS.values():
                for s in group:
                    names=[f"tess2020000000000-s{s:04d}-{tic:016d}-0001-s_lc.fits"
                           for tic in (s,s+100,s+200)]
                    (p/f"sector-{s}.sh").write_text("\n".join(names*2))
            r=select(p,set(SPLITS["development"]))
            for row in r["observations"]:
                self.assertNotIn(row["tic_id"],seen)
                seen.add(row["tic_id"])
                self.assertEqual(row["label"],"UNADJUDICATED")
            self.assertEqual(len(seen),12)
            self.assertEqual(len({x["sector"] for x in r["observations"]}),12)
            self.assertEqual(r,select(p,set(SPLITS["development"])))

    def test_unreplayed_or_duplicated_transformation_is_rejected(self):
        roster=dict(observations=[dict(tic_id=42,sector=5,split="evaluation")])
        log=[f"evaluation\t42\t5\t{m}\tFAILED\tFixtureFailure" for m in MODES]
        result=validate("\n".join(log),roster)
        self.assertEqual(len(result),len(MODES))
        for bad in (log[:-1],log+[log[0]]):
            with self.assertRaises(ValueError):
                validate("\n".join(bad),roster)

    def test_public_pilot_targets_are_excluded_from_release(self):
        r=json.loads((Path(__file__).parent/"pilot_2026_12_19_roster.json").read_text())
        ids={x["tic_id"] for x in r["observations"]}
        self.assertEqual(len(ids),12)
        self.assertTrue(ids<=prior_tics())
        self.assertFalse(ids & prior_tics(include_method_pilot=False))
