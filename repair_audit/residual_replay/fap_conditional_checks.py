import tempfile
import unittest
from pathlib import Path
import numpy as np
from fap_conditional import MODES, upper, read, tail_holdout, summary

class ConditionalTest(unittest.TestCase):
    def test_exact_zero(self):
        for alpha,n in [(0.01,299),(0.001,2995)]:
            self.assertGreater(upper(0,n-1),alpha)
            self.assertLessEqual(upper(0,n),alpha)
            self.assertAlmostEqual(upper(0,n),1-0.05**(1/n))
        self.assertEqual(upper(8,8),1)

    def test_error_budget_is_conservative(self):
        self.assertGreater(upper(0,200,.05/8),upper(0,200,.05))
        with self.assertRaises(ValueError):upper(2,1)

    def test_duplicate_missing_unexpected_and_nonfinite(self):
        with tempfile.TemporaryDirectory() as d:
            f=Path(d)/"trace"
            def ln(mode,i,score="10"):
                return f"1\t20\t{mode}\t{i}\t3400\t1\t{score}\t1\t.2\t.1\t.05\t.03\t8\t90\t0\n"
            rows=[ln("observed",0),*(ln(m,i) for m in MODES for i in [0,1])]
            f.write_text("".join(rows))
            self.assertEqual(len(read(f,[(1,20,2)])),9)
            x=summary(read(f,[(1,20,2)]),[(1,20,2)])
            self.assertEqual(x["individual_fap"],"UNAVAILABLE")
            self.assertTrue(all(v["exceedances"]==2 for v in x["trials"]["1"]["model_diagnostics"].values()))
            for bad in [rows[:-1],rows+rows[:1],rows+[ln("other",0)],rows+[ln(MODES[0],3)], [ln("observed",0,"NaN")]+rows[1:]]:
                with self.subTest(bad=bad[-1]):
                    f.write_text("".join(bad))
                    with self.assertRaises(ValueError):read(f,[(1,20,2)])

    def test_model_tail_control(self):
        rng=np.random.default_rng(42)
        a=rng.exponential(size=12000)
        results=tail_holdout(a)
        for v in results.values():
            self.assertLess(abs(v["shape"]),.12)
            self.assertEqual(v["0.01"]["holdout_n"],6000)
            self.assertGreater(v["0.01"]["holdout_exceedances"],15)
        self.assertIsNone(tail_holdout([1,2]))
        self.assertEqual(tail_holdout([1]*200),{})

if __name__=="__main__":unittest.main()
