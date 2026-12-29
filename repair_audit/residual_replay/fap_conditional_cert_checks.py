"""Audit only: finite exact controls for conditional envelopes, not a FAP."""
from fractions import Fraction as F
from itertools import product
import math
import unittest


def law(bits, transition):
    p, h = F(1), ()
    for s in bits:
        q = transition[h]
        p *= q if s else 1-q
        h += (s,)
    return p


class SequentialSafetyChecks(unittest.TestCase):
    def test_exact_ville_under_dependent_signs(self):
        histories = [()] + list(product((0,1), repeat=1)) + list(product((0,1), repeat=2))
        cap, a = F(3,5),F(1)
        for setting in product((F(1,10),cap),repeat=7):
            transitions = dict(zip(histories,setting))
            for threshold in (F(7,5), F(3,2), F(2), F(5,2)):
                mass=F(0)
                for signs in product((0,1),repeat=3):
                    wealth, hit=F(1),False
                    for x in signs:
                        wealth *= 1+a*(x-cap)
                        hit = hit or wealth >= threshold
                    if hit:
                        mass += law(signs,transitions)
                self.assertLessEqual(mass,1/threshold)

    def test_downward_calibration_bet(self):
        p,lam=F(3,5),F(3,2)
        for theta in (F(3,5),F(4,5),F(1)):
            self.assertLessEqual(theta*(1+lam*(p-1))+(1-theta)*(1+lam*p),1)
        self.assertGreaterEqual(1+lam*(p-1),0)

    def test_budget_and_zero_event_sample(self):
        eta, leakage, alpha = .002,.001,.01
        remaining=alpha-eta-leakage
        self.assertAlmostEqual(remaining**.1,.6088492901034993)
        self.assertEqual(math.ceil(-math.log2(remaining/10)),11)
        self.assertLessEqual((1-remaining)**885,eta)
        self.assertGreater((1-remaining)**884,eta)
        self.assertAlmostEqual(sum(eta/(n*(n+1)) for n in range(1,101)),eta*(1-1/101))

    def test_average_not_max_and_unseen_target_nonidentified(self):
        p=[F(1,2)]*99+[F(1)]
        self.assertEqual(sum(p)/len(p),F(101,200))
        self.assertEqual(max(p),1)
        rho=F(1,1000)
        self.assertGreater((1-rho)**100,F(9,10))


if __name__=="__main__":
    unittest.main()
