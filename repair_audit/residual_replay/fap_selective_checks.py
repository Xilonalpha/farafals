from itertools import product
import unittest

from fap_selective import berger_exact, holm, merge_and, merge_or, ranks


class SelectiveProofChecks(unittest.TestCase):
    def test_exact_orbit_including_zero_and_equal_tail(self):
        for v in ([1,2,3,4,5,6,7],[0,2,2,3,3,4,5]):
            p=[berger_exact([a*s for a,s in zip(v,sign)],0,0.)
               for sign in product([-1,1],repeat=len(v))]
            for i in range(len(p)+1):
                a=i/len(p)
                self.assertLessEqual(sum(s<=a for s in p),i)
        self.assertEqual(berger_exact([0]*7,0,0.),1.)
    def test_selection_counterexample(self):
        x=[2,3,7,12,15,19,23]
        self.assertEqual(berger_exact(x,0,0.),1/128)
        # selector "all positive" has only this sign pattern, hence true slice rank 1
        self.assertEqual(sum(all(i*j>0 for i,j in zip(x,s)) for s in product([-1,1],repeat=7)),1)

    def test_berger_exact_endpoint(self):
        values=[-4,-3,1,1,2,3,7]
        vals=[berger_exact(values,b,0.) for b in range(-9,9)]
        self.assertEqual(vals,sorted(vals))
        self.assertAlmostEqual(berger_exact(values,2,.002),
                               min(1.,berger_exact(values,2,0.)+.002))
        self.assertEqual(berger_exact([3]*7,3,0.),1.)

    def test_family_keeps_ineligible_denominator(self):
        population={"candidate":1/128,**{f"noteligible-{i}":1.0 for i in range(5)}}
        self.assertEqual(holm(population),[])
        self.assertEqual(holm({"candidate":1/128}),["candidate"])
        self.assertEqual(merge_and([.005,.02]),.02)
        self.assertEqual(merge_or([.005,.02]),.01)
        self.assertEqual(ranks([4,3,1,4]),.5)
if __name__=="__main__":unittest.main()
