"""Audit only: exact conditioning and photon-budget examples, never a FAP."""
from fractions import Fraction as F
from math import comb, factorial
import unittest
from scipy.stats import binom
from scipy.optimize import brentq


def poisson_conditional(n,a,b):
    weights=[a**k*b**(n-k)/F(factorial(k)*factorial(n-k)) for k in range(n+1)]
    return [w/sum(weights) for w in weights]


def binomial_exact(n,p):
    return [comb(n,k)*p**k*(1-p)**(n-k) for k in range(n+1)]


class DetectorBenchmarkChecks(unittest.TestCase):
    def test_exact_conditional_factorization(self):
        for n in range(31):
            for a,b in [(F(1),F(1)),(F(19,5),F(8,3)),(F(1,8),F(13))]:
                self.assertEqual(poisson_conditional(n,a,b),binomial_exact(n,a/(a+b)))

    def test_swap_and_ties(self):
        for n in range(31):
            w=binomial_exact(n,F(1,2))
            self.assertEqual(w,w[::-1])
            self.assertLessEqual(sum(w[n//2+1:]),F(1,2))
            self.assertEqual(sum(w[n//2+1:]),(1-(w[n//2] if not n%2 else 0))/2)

    def test_hypothetical_exposure_balance_needed(self):
        cap=.007**.1
        for n in (10_000,1_000_000,100_000_000):
            rho=brentq(lambda r: binom.sf(n//2,n,(1+r)/2)-cap,0.,.1)
            assert abs(binom.sf(n//2,n,(1+rho)/2)-cap)<1e-8
            print(f"ILLUSTRATIVE_COUNTS {n} RHO_PPM {rho*1e6:.3f}: not a TESS bound")

    def test_marginal_penalty_unadjudicated_cases(self):
        w=[F(60,100),F(39,100),F(1,100)]
        upper=[F(1,1000),F(1,1000),F(1)]
        self.assertGreater(sum(a*b for a,b in zip(w,upper)),F(1,100))


if __name__=="__main__":
    unittest.main()
