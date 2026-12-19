from itertools import product
import unittest

import numpy as np
from fap_invariance_math import (q_orth, block_ids, enumerate_p, gaussian_kl_tv,group_kl_tv,
                                 orbit_lr_bound, conservative_orbit, gaussian_eigen_envelope,gap_beta_budget)

class SignInvariance(unittest.TestCase):
    def test_pairwise_independent_signs_are_not_joint(self):
        z=np.array([[(-1)**((j&i).bit_count()%2) for j in range(1,8)] for i in range(8)])
        np.testing.assert_array_equal(z.mean(axis=0),np.zeros(7))
        np.testing.assert_array_equal(z.T@z,8*np.eye(7))
        self.assertEqual(int(np.all(z==1,axis=1).sum()),1)
        self.assertEqual(enumerate_p(z[0]),(1,128))
        self.assertEqual(enumerate_p(np.ones(31)),(1,2**31))
        self.assertEqual(1/len(z),.125)

    def test_nuisance_projection(self):
        t=np.linspace(-1,1,25)
        x=(abs(t)<.3).astype(float)
        w=q_orth(x,t)
        self.assertAlmostEqual(w@(43+20*t-2*x),2,places=11)
        self.assertAlmostEqual(w@(43+20*t),0,places=11)

    def test_orbit_log_ratio_against_exhaustive_enumeration(self):
        R=np.array([[1.,.1,.2],[.1,1.3,-.25],[.2,-.25,.9]])
        mu=np.array([.02,-.1,.4])
        z=np.array([.9,-1.1,.6])
        ids=np.array([0,1,1])
        K=np.linalg.solve(R,np.eye(3))
        scores=[]; weights=[]
        for signs in product([-1,1],repeat=2):
            x=z*np.array(signs)[ids]
            scores.append(x.sum())
            weights.append(-.5*((x-mu)@K@(x-mu)))
        weights=np.array(weights)
        d=orbit_lr_bound(z,R,ids,mu)
        self.assertGreaterEqual(d+1e-12,float(np.ptp(weights)))
        A=np.array(scores)>=z.sum()-1e-12
        q=float(A.mean())
        p=np.exp(weights[A]).sum()/np.exp(weights).sum()
        self.assertLessEqual(p,conservative_orbit(q,d)+1e-12)
        self.assertEqual(orbit_lr_bound(z,np.eye(3),ids),0)
        self.assertAlmostEqual(conservative_orbit(q,0.),q)

    def test_kl_and_gap_budget(self):
        q=np.array([[1.,.4],[.4,1.]])
        a,b=group_kl_tv(np.zeros(2),q,np.eye(2))
        self.assertAlmostEqual(a,-.5*np.log(1-.4**2))
        self.assertAlmostEqual(b,np.sqrt(a/2))
        self.assertLess(gaussian_eigen_envelope(20,.003),.005)
        self.assertGreater(gaussian_eigen_envelope(20,.004),.005)
        self.assertAlmostEqual(gap_beta_budget([.001,.002],[.0005],.0005),.004)
        self.assertEqual(block_ids(np.array([0.,2.,5.,12.]),np.array([.5,2.5,5.5,12.5]),3).tolist(),[0,0,0,1])

if __name__=="__main__":unittest.main()
