"""Audit prospective target-level FAP calibration evidence; never publish an app FAP."""
from bisect import bisect_left
from fractions import Fraction
from math import exp, fsum, isfinite, lgamma, log, log1p

MIN_CALIBRATION_TARGETS = 999
# Prespecified validation levels. Allow at most a 50% inflation above each
# nominal level. Each exact one-sided test gets 0.025 of the 0.05 error budget.
LEVELS = (Fraction(1, 100), Fraction(1, 20))
TAIL_ERROR = 0.025

def _binomial_cdf_at_p(k, n, p):
    if p == 0 or k >= n:
        return 1.0
    if p == 1:
        return 0.0
    ln = lgamma(n + 1)
    return min(1.0, fsum(exp(ln-lgamma(j+1)-lgamma(n-j+1) +
                            j*log(p)+(n-j)*log1p(-p)) for j in range(k+1)))

def exact_upper(k, n, error=TAIL_ERROR):
    """One-sided Clopper-Pearson upper bound under IID Bernoulli assumptions."""
    if type(k) is not int or type(n) is not int or not (0 <= k <= n and n > 0):
        raise ValueError("Invalid binomial counts")
    if not isfinite(error) or not 0 < error < 1:
        raise ValueError("Invalid tail error")
    if k == n:
        return 1.0
    if k == 0:
        from math import expm1
        return -expm1(log(error)/n)
    lo, hi = 0.0, 1.0
    for _ in range(54):
        mid = (lo + hi) / 2
        if _binomial_cdf_at_p(k, n, mid) > error:
            lo = mid
        else:
            hi = mid
    return hi

def minimum_n_with_zero_events(ceiling, error=TAIL_ERROR):
    from math import ceil
    return ceil(log(error)/log1p(-float(ceiling)))

def conditional_validation_design(n, nominal):
    """Power at true conditional rejection rate = nominal (not achieved FAP)."""
    if type(n) is not int or n < 1 or nominal not in LEVELS:
        raise ValueError("Invalid validation design")
    ceiling = float(nominal*Fraction(3,2))
    lo, hi = -1, n
    while lo+1 < hi:
        mid = (lo+hi)//2
        if _binomial_cdf_at_p(mid,n,ceiling) <= TAIL_ERROR:
            lo = mid
        else:
            hi = mid
    return dict(validation_targets=n, nominal=float(nominal),
                max_passing_events=lo,
                conditional_power=0.0 if lo == -1 else _binomial_cdf_at_p(lo,n,float(nominal)))

def assess(calibration, held_out, *, fixed_endpoint):
    """Compare two maps from independent TICs to complete target-search maxima.

    An output statistical screen is conditional on externally established
    exchangeability and target independence; this script verifies neither.
    A target spanning multiple sectors contributes ONE maximum. A common
    calibration reference is held fixed for this validation, not resampled.
    """
    if fixed_endpoint not in {"max_uncensored_sde", "max_signal_residue"}:
        raise ValueError("Freeze one supported endpoint before testing")
    ids = set(calibration) | set(held_out)
    if any(type(x) is not int or x <= 0 for x in ids):
        raise ValueError("Invalid target identity")
    if set(calibration) & set(held_out):
        raise ValueError("Validation targets overlap calibration")
    if any(type(x) not in (int,float) or not isfinite(x) or x < 0
           for population in (calibration, held_out) for x in population.values()):
        raise ValueError("Missing or invalid target maximum")
    n, m = len(calibration), len(held_out)
    sorted_cal = sorted(calibration.values())
    ranks = [Fraction(1+n-bisect_left(sorted_cal,value),1+n)
             for value in held_out.values()]
    levels = []
    for alpha in LEVELS:
        ceiling = alpha*Fraction(3,2)
        k = sum(rank <= alpha for rank in ranks)
        upper = exact_upper(k,m) if m else None
        testable = n >= MIN_CALIBRATION_TARGETS and m >= minimum_n_with_zero_events(ceiling)
        levels.append(dict(nominal=float(alpha), allowed=float(ceiling), events=k,
                           validation_upper_bound=upper if testable else None,
                           min_validation_if_zero=minimum_n_with_zero_events(ceiling),
                           conditional_screen_pass=testable and upper <= float(ceiling)))
    return dict(endpoint=fixed_endpoint, calibration_targets=n, validation_targets=m,
                minimum_rank=1/(n+1) if n else None, levels=levels,
                conditional_screen_pass=all(x["conditional_screen_pass"] for x in levels),
                individual_fap="UNAVAILABLE", survey_fap="UNAVAILABLE")

def holm_adjust(p_values):
    """Optional family correction only for independently justified valid p-values.

    Arbitrary dependence is allowed between valid marginal p-values. This does
    not calculate P(any alarm), and cannot turn an SDE into a valid p-value.
    """
    if any(not isfinite(p) or not 0 <= p <= 1 for p in p_values):
        raise ValueError("Invalid marginal p-value")
    order = sorted(range(len(p_values)), key=p_values.__getitem__)
    result = [None] * len(order)
    prior = 0.0
    for i, original in enumerate(order):
        prior = min(1.0,max(prior,(len(order)-i)*p_values[original]))
        result[original] = prior
    return result
