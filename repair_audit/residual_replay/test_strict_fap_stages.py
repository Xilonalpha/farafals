import unittest
from strict_fap_stages import assess_strict, plan

class StrictStageTests(unittest.TestCase):
    def test_exact_cap_design_against_independent_binomial_fixtures(self):
        for stage,n,min_zero,power in (
            ("1pct",12000,368,0.940950481242882),
            ("0p1pct",120000,3688,0.9403625176359766),
        ):
            design=plan(stage)
            self.assertEqual(design["validation_targets"],n)
            self.assertEqual(design["zero_event_absolute_minimum"],min_zero)
            self.assertEqual(design["max_passing_events"],98)
            self.assertAlmostEqual(design["illustrative_power_at_operating_rate"],power,8)

    def test_strict_boundary_and_failure_do_not_publish(self):
        calibration={i:float(i) for i in range(1,10001)}
        base={i:9931 for i in range(10001,22001)}
        # Exactly 70 highest reference scores begin at 9931; ties do not pass.
        for events,expected in [(98,True),(99,False)]:
            held=base.copy()
            held.update({i:9932 for i in range(10001,10001+events)})
            r=assess_strict(calibration,held,stage="1pct")
            self.assertEqual(r["events"],events)
            self.assertEqual(r["conditional_screen_pass"],expected)
            self.assertEqual(r["survey_fap"],"UNAVAILABLE")

    def test_incomplete_overlap_and_nan_fail_closed(self):
        r=assess_strict({1:2.},{2:0.},stage="0p1pct")
        self.assertFalse(r["conditional_screen_pass"])
        self.assertEqual(r["status"],"PREDECLARED_SAMPLE_NOT_COMPLETE")
        for a,b in [({1:2.},{1:3.}),({1:float("nan")},{2:3.})]:
            with self.assertRaises(ValueError):
                assess_strict(a,b,stage="1pct")
