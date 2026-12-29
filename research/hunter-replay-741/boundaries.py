"""Independent order-statistic and exact binomial boundary checks. No target reader."""
import json
import math
from decimal import Decimal as D
from scipy.stats import beta

def exact_probability(k,n):
    # At p=0.01 compute P(X<=k) as an exact rational with denominator 100**n.
    numerator=sum(math.comb(n,i)*99**(n-i) for i in range(k+1))
    denominator=100**n
    return (numerator*40<=denominator, float(D(numerator)/D(denominator)))

def run():
    if not __debug__: raise RuntimeError("run without -O")
    n=12000
    checks=[]
    for k in [98,99]:
        passes,cdf=exact_probability(k,n)
        upper=float(beta.ppf(.975,k+1,n-k))
        assert passes==(upper<=.01)==(k==98)
        checks.append(dict(exceedances=k,cp_upper=upper,exact_cdf_at_cap=cdf,passes=passes))
    # Synthetic cross-language reference for Terminal.kt. No protected roster or observations.
    scores=[2.,9.,1.,9.,0.]
    tails=[(1+sum(x>=s for x in range(1,5)))/5 for s in scores]
    assert [i for i,x in enumerate(tails) if x==min(tails)]==[1,3]
    assert math.isclose(-math.log(min(tails)),math.log(5))
    calibration=list(range(10,10010))
    boundary=sorted(calibration)[-70]
    assert boundary==9940 and sum(x>boundary for x in calibration)==69
    assert sum(x>boundary for x in [boundary-1,boundary,boundary+1])==1
    return dict(scope='SYNTHETIC_BOUNDARY_TESTS_ONLY',synthetic_cutoff=boundary,
                target_count_for_arithmetic=n,limit=.01,one_sided=.975,checks=checks,
                empirical_validation=False, real_threshold=None, fap=None)

if __name__=='__main__': print(json.dumps(run(),indent=2,allow_nan=False))
