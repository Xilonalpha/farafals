import unittest

import celerite2
import numpy as np
from scipy.linalg import expm, solve_continuous_lyapunov

from fap_noise_models import (W, STEP, carma_term, compare, covariance, fixed_gls,
                              fit_models, grid, matrix, windows)

class NoiseChecks(unittest.TestCase):
    def test_published_bjd_to_btjd_anchor(self):
        from fap_noise_replay import CATALOG_WASP, TESS_BTJD_ZERO
        from fap_noise_inputs import PLAN
        self.assertEqual(PLAN['known'][0],25155310)
        self.assertEqual(PLAN['known'][2],98)
        self.assertAlmostEqual(CATALOG_WASP[1]+TESS_BTJD_ZERO,2458827.416215,places=8)
        self.assertAlmostEqual(CATALOG_WASP[1],1827.416215,places=8)

    def test_carma_against_continuous_state(self):
        for v in ([.7,.3,2.,.4,.2],[1,4,10,.05,.1],[.9,9,1.4,.8,.15]):
            signal, decay, freq, b, extra=v
            A=np.array([[0,1],[-(decay**2+freq**2),-2*decay]])
            P=solve_continuous_lyapunov(A,-np.diag([0,1]))
            C=np.array([1,b])
            t=np.array([0,.021,.063,.17,.9,1.32,2.4])
            expected=signal*np.array([C@expm(A*i)@P@C/(C@P@C) for i in t])
            p=np.log(v)
            gp=celerite2.GaussianProcess(carma_term(p))
            gp.compute(t,diag=np.full(len(t),extra))
            np.testing.assert_allclose(carma_term(p).get_value(t),expected,rtol=1e-10,atol=1e-12)
            y=np.cos(4*t)
            cov=np.array([[signal*(C@expm(A*abs(i-j))@P@C)/(C@P@C) for i in t] for j in t])+extra*np.eye(len(t))
            np.testing.assert_allclose(gp.apply_inverse(y),np.linalg.solve(cov,y),rtol=1e-10,atol=1e-12)

    def test_gap_preserved_and_window_disjoint(self):
        k=np.r_[np.arange(W+4),np.arange(3*W,4*W)]
        q=windows(k)
        self.assertEqual(len(q),2)
        self.assertTrue(all(np.all(np.diff(k[row])==1) for row in q))
        self.assertAlmostEqual(matrix(np.array([1,4]),np.ones(2),np.linspace(1,.1,10),True)[0,1],.7)

    def test_fixed_gls_depth_not_probability(self):
        k=np.arange(1024)
        t=(k+.5)*STEP
        period,epoch,hours=2.1,.17,3.8
        j=(t-epoch)/period
        y=.08-.125*(abs(j-np.rint(j))*period<hours/48)
        r=np.zeros(len(k));r[0]=1
        g=fixed_gls(k,y,np.full(len(k),.5),r,True,(period,epoch,hours))
        self.assertAlmostEqual(g["depth"],.125)
        self.assertEqual(g["status"],"DIAGNOSTIC_ONLY")
        self.assertNotIn("p",g)

    def test_welch_taper_and_white_examples(self):
        rng=np.random.default_rng(128)
        k=np.arange(512)
        y=rng.normal(size=len(k))
        d=np.full(len(k),.2)
        f=fit_models(k,y,d)
        r,add=covariance("welch_bartlett",f["welch_bartlett"],len(k))
        np.linalg.cholesky(matrix(k,d,r,add))
        r,add=covariance("white",f["white"],len(k))
        q=compare(k,y,d,r,add)
        self.assertLess(q["acf_mae"],.15)
        self.assertAlmostEqual(q["innovation_sd"],1,places=2)
        self.assertEqual(len(q["psd"]["observed"]),65)
if __name__=="__main__":unittest.main()
