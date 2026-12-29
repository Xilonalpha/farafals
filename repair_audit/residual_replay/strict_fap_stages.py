"""Predeclared strict FAP cap checks on audited, independent target maxima.

The output is conditional statistical evidence, never automatic release.
"""
from fractions import Fraction
from math import isfinite
from heldout_fap_gate import _binomial_cdf_at_p, exact_upper, minimum_n_with_zero_events

TAIL_ERROR = 0.025
STAGES = {
    "1pct": (Fraction(1,100), 10_000, 12_000),
    "0p1pct": (Fraction(1,1000), 100_000, 120_000),
}

def plan(stage):
    cap, ref_n, val_n = STAGES[stage]
    operating = cap * Fraction(7,10)
    lo, hi = -1, val_n
    while lo+1<hi:
        mid=(lo+hi)//2
        if _binomial_cdf_at_p(mid,val_n,float(cap))<=TAIL_ERROR:
            lo=mid
        else:
            hi=mid
    return dict(stage=stage, cap=float(cap), planned_operating_rank=float(operating),
                reference_targets=ref_n, validation_targets=val_n,
                max_passing_events=lo,
                illustrative_power_at_operating_rate=_binomial_cdf_at_p(lo,val_n,float(operating)),
                zero_event_absolute_minimum=minimum_n_with_zero_events(cap,TAIL_ERROR))

def assess_strict(calibration, held_out, *, stage):
    """Call only after provenance verification and external scientific independence review.

    The selected *reference* is fixed before scoring the validation set. Each target
    contributes its complete predeclared search maximum once. A held-out score tied
    at the boundary is not a rejection (conservative plus-one ranks).
    """
    design=plan(stage)
    cap, ref_n, val_n=STAGES[stage]
    if set(calibration)&set(held_out):
        raise ValueError("Reference and confirmatory targets overlap")
    if any(type(x) is not int or x<=0 for group in (calibration,held_out) for x in group):
        raise ValueError("Invalid target identifier")
    if any(type(score) not in (int,float) or not isfinite(score) or score<0
           for group in (calibration,held_out) for score in group.values()):
        raise ValueError("Missing or invalid complete-search maximum")
    if (len(calibration),len(held_out))!=(ref_n,val_n):
        return dict(**design, observed_reference=len(calibration), observed_validation=len(held_out),
                    status="PREDECLARED_SAMPLE_NOT_COMPLETE", conditional_screen_pass=False,
                    individual_fap="UNAVAILABLE", survey_fap="UNAVAILABLE")
    q=int((ref_n+1)*cap*Fraction(7,10))
    if not 1<=q<=ref_n:
        raise ValueError("Reference is too small for the planned rank threshold")
    boundary=sorted(calibration.values())[-q]
    events=sum(value>boundary for value in held_out.values())
    upper=exact_upper(events,val_n,TAIL_ERROR)
    return dict(**design, events=events, boundary=boundary, cp_upper_97p5=upper,
                status="CONDITIONAL_ONLY", conditional_screen_pass=upper<=float(cap),
                individual_fap="UNAVAILABLE",survey_fap="UNAVAILABLE")

if __name__=="__main__":
    import json
    print(json.dumps({s:plan(s) for s in STAGES},indent=2,allow_nan=False))
