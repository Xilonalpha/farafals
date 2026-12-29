import unittest
from fractions import Fraction
from heldout_fap_gate import (assess, conditional_validation_design, exact_upper, holm_adjust,
                              minimum_n_with_zero_events)

ENDPOINT = dict(fixed_endpoint="max_uncensored_sde")

class HeldoutFapGateTests(unittest.TestCase):
    def test_exact_fixtures(self):
        self.assertAlmostEqual(exact_upper(0,20),0.16843347098308534)
        self.assertAlmostEqual(exact_upper(3,100),0.0851760529739410)
        self.assertEqual(exact_upper(100,100),1.0)
        self.assertEqual(minimum_n_with_zero_events(.015),245)
        self.assertEqual(minimum_n_with_zero_events(.075),48)

    def test_design_power_independent_binomial_fixtures(self):
        for n, alpha, expected_events, expected_power in (
            (244, Fraction(1,100), -1, 0.0),
            (245, Fraction(1,100), 0, 0.085236),
            (1000,Fraction(1,100), 7, 0.218863),
            (5000,Fraction(1,100), 58, 0.884753),
            (1000,Fraction(1,20), 58, 0.889438),
        ):
            design=conditional_validation_design(n,alpha)
            self.assertEqual(design["max_passing_events"], expected_events)
            self.assertAlmostEqual(design["conditional_power"],expected_power,places=6)

    def test_missing_and_inadequate_evidence_remains_unavailable(self):
        report = assess({i:0 for i in range(1,21)}, {}, **ENDPOINT)
        self.assertEqual(report["minimum_rank"],1/21)
        self.assertFalse(report["conditional_screen_pass"])
        self.assertEqual(report["individual_fap"],"UNAVAILABLE")
        self.assertEqual(report["survey_fap"],"UNAVAILABLE")

    def test_validation_is_conditional_and_does_not_publish(self):
        ref = {i:10 for i in range(1,1000)}
        equal = {i:10 for i in range(1000,1300)}
        exceeded = {i:20 for i in equal}
        done = assess(ref,equal,**ENDPOINT)
        self.assertTrue(done["conditional_screen_pass"])
        self.assertEqual(done["levels"][0]["events"],0)
        self.assertEqual(done["survey_fap"],"UNAVAILABLE")
        self.assertFalse(assess(ref,exceeded,**ENDPOINT)["conditional_screen_pass"])

    def test_overlap_nonfinite_unknown_endpoint(self):
        for calibration, validation in (({1:5},{1:4}), ({1:float("nan")},{2:5}), ({1:None},{2:5})):
            with self.assertRaises(ValueError):
                assess(calibration,validation,**ENDPOINT)
        with self.assertRaises(ValueError):
            assess({1:5},{2:4},fixed_endpoint="censored_sde")

    def test_holm_scaled_step_down_and_input_order(self):
        self.assertEqual(holm_adjust([.03,.01,.03]),[.06,.03,.06])
        self.assertEqual(holm_adjust([.95,.6]),[1,1])
        with self.assertRaises(ValueError):
            holm_adjust([float("nan")])

if __name__ == "__main__":
    unittest.main()
