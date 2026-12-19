"""Audit only: exhaustive conditional rank checks, no mission FAP."""
from fractions import Fraction as F
from itertools import product
import unittest


def right_tails(scores, weights):
    return [sum(q for y, q in zip(scores, weights) if y >= x) for x in scores]


class FinitePhaseProofControls(unittest.TestCase):
    def assert_super_uniform(self, p, weights):
        for x in set(p):
            self.assertLessEqual(sum(q for v,q in zip(p,weights) if v <= x), x)

    def test_weighted_ranks_and_ties(self):
        for a,b,c in product(range(1,8), repeat=3):
            weights = [F(k,a+b+c) for k in (a,b,c)]
            for scores in product(range(3), repeat=3):
                self.assert_super_uniform(right_tails(scores,weights),weights)

    def test_likelihood_envelope(self):
        q = [F(1,3)]*3
        kappa,delta=F(5,4),F(1,10)
        for a in range(11):
            for b in range(11-a):
                p_true = [F(k,10) for k in (a,b,10-a-b)]
                for scores in product(range(3),repeat=3):
                    r = right_tails(scores,q)
                    if any(sum(w for z,w in zip(r,p_true) if z <= x) > kappa*x+delta for x in set(r)):
                        continue
                    self.assert_super_uniform([min(1,kappa*x+delta) for x in r],p_true)

    def test_uniform_marginal_does_not_prevent_phase_lock(self):
        k=128
        q=[F(1,k)]*k
        for ghost in range(k):
            scores=[i==ghost for i in range(k)]
            self.assertLess(right_tails(scores,q)[ghost],F(1,100))
        self.assertGreaterEqual(F(6,5)/150+F(2,1000),F(1,100))
        self.assertGreater(F(6,5)/149+F(2,1000),F(1,100))


if __name__ == "__main__":
    unittest.main()
