"""Synthetic adapter-contract tests only; no physical model imports or provider access."""
import math,unittest,os
from pathlib import Path
import numpy as np
from unittest.mock import patch
import estimators as e

class EstimatorContract(unittest.TestCase):
    def test_budget_and_impossible_mass(self):
        f=e.Counter(lambda u:np.array([-np.inf,0.]),"smc",2)
        y=f(np.zeros((2,5)))
        self.assertTrue(np.isneginf(y[0]))
        self.assertEqual((f.n,f.completed,f.zeros),(2,2,1))
        with self.assertRaises(e.BudgetExhausted):f(np.zeros((1,5)))
        self.assertEqual((f.n,f.blocked_requests),(2,1))
        self.assertAlmostEqual(e._logmean(y),-math.log(2))
    def test_invalid_result_charged_but_unavailable(self):
        f=e.Counter(lambda u:np.array([np.nan]),"smc",2)
        with self.assertRaises(ValueError):f(np.zeros((1,5)))
        self.assertEqual((f.n,f.completed,f.invalid_output_rows),(1,0,1))
    def test_zero_support_is_not_zero_evidence(self):
        def impossible(u):return np.full(len(u),-np.inf)
        a=e.run_estimator("adaptive_defensive_is",impossible,e.replicate_seed("adaptive_defensive_is",0))
        self.assertEqual(a["calls"],32768);self.assertEqual(a["zero_calls"],32768)
        self.assertIsNone(a["logz"]);self.assertIsNone(a["half_budget_logz"])
        self.assertEqual(a["status"],"NO_EVAL_SUPPORT")
        self.assertEqual(a["stage_calls"],{"pilot":8192,"evaluation_half":8192,"evaluation_remaining":16384})
        b=e.run_estimator("smc",impossible,e.replicate_seed("smc",0))
        self.assertEqual(b["calls"],512);self.assertEqual(b["status"],"NO_INITIAL_SUPPORT")
        self.assertIsNone(b["logz"]);self.assertIsNone(b["raw_gate_pass"])
    def test_nonconstant_adaptive_uses_rng_api_and_exact_half_budget(self):
        # A nonphysical strictly positive bounded smooth kernel, intentionally not
        # any of the earlier benchmark fixtures. Only bookkeeping/finite contract.
        def logf(u):return -np.sum((u-.5)**2,axis=1)
        a=e.run_estimator("adaptive_defensive_is",logf,e.replicate_seed("adaptive_defensive_is",1))
        self.assertEqual(a["status"],"COMPLETE")
        self.assertIn(a["kmeans_rng_api"],("seed","rng"))
        if a["scipy_version"]=="1.13.1":self.assertEqual(a["kmeans_rng_api"],"seed")
        self.assertEqual(a["proposal_fallback"],"NONE")
        self.assertEqual(a["calls"],32768);self.assertEqual(a["completed_calls"],32768)
        self.assertEqual(a["callback_calls"],64);self.assertEqual(a["finite_calls"],32768)
        self.assertEqual(a["stage_calls"],{"pilot":8192,"evaluation_half":8192,"evaluation_remaining":16384})
        self.assertTrue(math.isfinite(a["logz"]) and math.isfinite(a["half_budget_logz"]))
    def test_cluster_api_error_not_masked_by_fallback(self):
        def fake(u,k,iter=10,minit="++",missing="raise",*,seed=None):raise TypeError("API error")
        with patch.object(e,"kmeans2",fake):
            a=e.run_estimator("adaptive_defensive_is",lambda u:np.zeros(len(u)),e.replicate_seed("adaptive_defensive_is",2))
        self.assertEqual(a["status"],"ERROR_TypeError");self.assertEqual(a["calls"],8192)
        self.assertIsNone(a["logz"])
    def test_unverified_dynesty_cannot_execute(self):
        def fail(_):raise AssertionError("must not call")
        a=e.run_estimator("dynesty",fail,e.replicate_seed("dynesty",0))
        self.assertEqual(a["calls"],0);self.assertIsNone(a["logz"])
    def test_verified_dynesty_wheel_smooth_nonphysical_kernel(self):
        # Required no-astronomy runtime preflight. Driver supplies exact verified bytes.
        path=os.environ.get("DEB_DYNESTY_WHEEL")
        self.assertTrue(path,"Pinned wheel path required for preflight")
        module=e.load_verified_dynesty_wheel(Path(path).read_bytes())
        self.assertEqual(module.__version__,"3.2.0")
        def logf(u):return -.2*np.sum(u,axis=1)
        a=e.run_estimator("dynesty",logf,e.replicate_seed("dynesty",1),dynesty_module=module)
        self.assertEqual(a["status"],"DLOGZ_STOP")
        self.assertTrue(-1.<=a["logz"]<=0.)
        self.assertEqual(a["calls"],a["native_calls"])
        self.assertEqual(a["calls"],a["callback_calls"]) # scalar physical callback accounting
        self.assertLess(a["estimated_dlogz_remaining"],.01)
        self.assertIsNone(a["raw_gate_pass"])
    def test_paired_summary_requires_four_complete_exact_seeds(self):
        method="adaptive_defensive_is";arms={}
        for i,arm in enumerate(e.ARMS):
            arms[arm]=[dict(seed=e.replicate_seed(method,r),method=method,status="COMPLETE",
                      logz=i*.3+r*.1,raw_gate_pass=True,half_full_gate_pass=True) for r in range(4)]
        s=e.summarize_paired(method,arms)
        self.assertEqual(s["arms"][e.ARMS[0]]["complete"],4)
        self.assertAlmostEqual(s["paired_delta_range"],0.)
        self.assertTrue(s["existing_raw_weight_protocol_fully_passed"])
        arms[e.ARMS[1]][1]["status"]="CAP_REACHED_CENSORED";arms[e.ARMS[1]][1]["logz"]=None
        s=e.summarize_paired(method,arms)
        self.assertIsNone(s["paired_delta_logz"]);self.assertFalse(s["existing_raw_weight_protocol_fully_passed"])
        arms[e.ARMS[0]][0]["seed"]=arms[e.ARMS[0]][1]["seed"]
        with self.assertRaises(ValueError):e.summarize_paired(method,arms)

if __name__=="__main__":unittest.main()
