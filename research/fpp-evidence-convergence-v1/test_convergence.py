"""Controlled checks of evidence arithmetic and index provenance; synthetic only."""
import math
import pathlib
import sys
import types
import unittest
import numpy as np
import run_convergence as runner
import weight_diagnostics as diag

class EvidenceDiagnostics(unittest.TestCase):
    def test_equal_finite_weights_and_zero_draws(self):
        z,k,ess,mcse,m,t10,t100=diag.calculate([0,0,-np.inf,-np.inf])
        self.assertAlmostEqual(z,-math.log(2)); self.assertEqual(k,2)
        self.assertAlmostEqual(ess,2); self.assertAlmostEqual(mcse,math.sqrt(1/3))
        self.assertAlmostEqual(m,0.5); self.assertEqual((t10,t100),(1.,1.))

    def test_log_shift_invariance_and_dominant_weight(self):
        a=np.array([10000.,9999.,9000.,-np.inf])
        x,y=diag.calculate(a),diag.calculate(a-20000)
        self.assertAlmostEqual(x[0]-y[0],20000)
        np.testing.assert_allclose(x[1:],y[1:])
        self.assertGreater(x[4],0.7)
        self.assertLess(x[2],2)

    def test_zero_and_invalid_weight_arrays(self):
        self.assertEqual(diag.calculate([-np.inf,-np.inf]),(None,0,None,None,None,None,None))
        for a in ([0,float("nan")],[0,np.inf],[0],[[0,0]]):
            with self.assertRaisesRegex(ValueError,"^INVALID_LOG_WEIGHTS$"):
                diag.calculate(a)

    def test_prefix_order_requires_same_full_draw_vector(self):
        source=types.SimpleNamespace(f_code=types.SimpleNamespace(co_name="mock"),
            f_lineno=10,f_locals={"lnL":np.array([3.,1.,-np.inf,2.]),
                "lnprior_companion":np.array([0.,-1.,-2.,-3.])})
        order={("mock",10):("lnL",True)}
        expected=np.array([3.,0.,-np.inf,-1.])
        runner.validate_draw_order(np,order,source,expected,4)
        for invalid in (expected[::-1],expected[:3],expected[np.isfinite(expected)]):
            with self.assertRaisesRegex(ValueError,"^ORDER_RUNTIME_ARRAY$"):
                runner.validate_draw_order(np,order,source,invalid,4)
        with self.assertRaisesRegex(ValueError,"^ORDER_RUNTIME_CALL$"):
            runner.validate_draw_order(np,{},source,expected,4)

    def test_convergence_and_spread_checks_fail_closed(self):
        good=diag.calculate(np.zeros(200))
        self.assertTrue(diag.numerical_scope_pass(good,good))
        bad=diag.calculate(np.r_[0.,np.full(199,-np.inf)])
        self.assertFalse(diag.numerical_scope_pass(good,bad))
        self.assertFalse(diag.numerical_scope_pass(diag.calculate(np.full(200,-1.)),good))
        self.assertTrue(diag.replicate_summary([0.,0.,0.,0.])["within_factor_two"])
        self.assertFalse(diag.replicate_summary([0.,0.,1.,0.])["within_factor_two"])
        self.assertFalse(diag.replicate_summary([0.,0.,None,0.])["within_factor_two"])
        self.assertFalse(diag.contrast_range([1.,0.,0.,0.])["within_factor_two"])

    def test_exact_pinned_source_order_call_map(self):
        import importlib.metadata
        package=pathlib.Path(importlib.metadata.distribution("triceratops").locate_file("triceratops"))
        result=runner.source_order_calls(package)
        self.assertEqual(len(result),21)
        self.assertEqual(result[("lnZ_TTP",155)],("lnL",False))
        self.assertEqual(result[("lnZ_TEB",366)],("lnL_twin",False))

if __name__=="__main__":
    unittest.main()
