"""Audit-only exact marginal bound; no runtime activation."""
import argparse
import json
import math
import unittest
from scipy.stats import beta, binom, hypergeom


def validate(x, n, missing):
    if any(type(v) is not int for v in (x,n,missing)) or min(x,n,missing)<0 or x+missing>n:
        raise ValueError("invalid counts")


def upper_iid(x,n,missing=0,*,alpha=.05,valid_design=False):
    validate(x,n,missing)
    if not 0<alpha<1: raise ValueError("invalid alpha")
    if n==0 or not valid_design:
        return None
    x+=missing
    if x==n: return 1.
    if not x: return -math.expm1(math.log(alpha)/n)
    return float(beta.isf(alpha,x+1,n-x))


def upper_finite_sample(x,n,M,missing=0,*,alpha=.05,uniform_design=False):
    validate(x,n,missing)
    if type(M) is not int or M<n or not 0<alpha<1:
        raise ValueError("invalid frame or alpha")
    if n==0 or not uniform_design:
        return None
    x+=missing
    lo,hi=0,M+1
    while lo+1<hi:
        mid=(lo+hi)//2
        if hypergeom.cdf(x,M,mid,n)>=alpha:
            lo=mid
        else:
            hi=mid
    return lo


def finite_panel(x,n,M,missing=0):
    validate(x,n,missing)
    if type(M) is not int or M<=0 or n>M:
        raise ValueError("invalid frame")
    return [x/M,(x+missing+M-n)/M]


def adjudication_summary(evidence):
    # External EB challenge records cannot promote themselves to deployment nulls.
    if evidence.get("certified_FAP") not in ("UNAVAILABLE",None):
        raise ValueError("unexpected evidence status")
    return dict(status="BLOCKED_NO_REPRESENTATIVE_ADJUDICATED_NULL_SAMPLE",
                independent_deployment_null_n=0, upper_95=upper_iid(0,0),
                threshold_001_passed=False, no_FAP_activated=True,
                challenge_evidence=evidence)


class ExactMarginalChecks(unittest.TestCase):
    def test_fixed_sample_299_boundary(self):
        self.assertGreater(upper_iid(0,298,valid_design=True),.01)
        self.assertLessEqual(upper_iid(0,299,valid_design=True),.01)
        self.assertIsNone(upper_iid(0,1000))
        self.assertIsNone(upper_iid(0,0,valid_design=True))

    def test_binomial_inversion_and_missing(self):
        for n in (3,10,299,2000):
            for x in (0,1,n-1):
                u=upper_iid(x,n,valid_design=True)
                self.assertAlmostEqual(binom.cdf(x,n,u),.05,places=9)
                self.assertGreaterEqual(upper_iid(x,n,1,valid_design=True),u)

    def test_exhaustive_finite_coverage(self):
        for M in range(2,17):
            for n in range(1,M+1):
                for K in range(M+1):
                    excluded=sum(hypergeom.pmf(x,M,K,n) for x in range(n+1)
                                 if upper_finite_sample(x,n,M,uniform_design=True)<K)
                    self.assertLessEqual(excluded,.05+1e-12)
        self.assertEqual(upper_finite_sample(2,11,11,uniform_design=True),2)
        self.assertIsNone(upper_finite_sample(0,10,100))
        self.assertEqual(finite_panel(2,10,20,1),[.1,.65])


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--evidence")
    parser.add_argument("--out")
    args,remaining=parser.parse_known_args()
    if args.evidence:
        if not args.out: raise SystemExit("--out is required with --evidence")
        with open(args.evidence) as f: value=adjudication_summary(json.load(f))
        with open(args.out,"w") as f: json.dump(value,f,indent=2)
        print("MARGINAL",value["status"],"independent n",value["independent_deployment_null_n"],"upper",value["upper_95"])
    else:
        unittest.main(argv=[__file__]+remaining)
