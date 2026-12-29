"""Audit only: integer exhaustive endpoint validation and published budgets."""
import math
import unittest


def bellman3(mask, n=0, prefix=0):
    """Integer numerator of the optimal mass, denominator 5**(3-n)."""
    if n == 3:
        return (mask >> prefix) & 1
    a = bellman3(mask, n+1, 2*prefix)
    b = bellman3(mask, n+1, 2*prefix+1)
    return max(3*a+2*b, 2*a+3*b)


def policy_weights(policy):
    """Explicit probability of each leaf under the chosen endpoint policy."""
    result = []
    for leaf in range(8):
        h, w = 0, 1
        for bit in (2, 1, 0):
            s = (leaf >> bit) & 1
            w *= 3 if s == ((policy >> h) & 1) else 2
            h = 2*h + 1 + s
        result.append(w)
    return result


class ExactControls(unittest.TestCase):
    def test_all_events_all_endpoint_laws(self):
        laws = [policy_weights(policy) for policy in range(128)]
        self.assertTrue(all(sum(w) == 125 for w in laws))
        for mask in range(256):
            event = [i for i in range(8) if mask & (1 << i)]
            direct = max(sum(w[i] for i in event) for w in laws)
            self.assertEqual(direct, bellman3(mask), mask)

    def test_budgets(self):
        self.assertGreater(0.55**7, 0.01)
        self.assertLess(0.55**8, 0.01)
        self.assertGreater(2**-6, 0.01)
        self.assertLess(2**-7, 0.01)
        for rate, n in [(0.01,299),(0.008,373),(0.005,598)]:
            self.assertEqual(math.ceil(math.log(.05)/math.log1p(-rate)),n)
            self.assertLessEqual((1-rate)**n,.05)
            self.assertGreater((1-rate)**(n-1),.05)


if __name__ == "__main__":
    unittest.main()
