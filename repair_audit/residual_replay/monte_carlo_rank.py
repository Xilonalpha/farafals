"""Conditional rank calculation only; does not establish exchangeability or calibrated FAP."""
import math

def conditional_rank(observed, null_maxima, planned_trials):
    if type(planned_trials) is not int or planned_trials < 999:
        raise ValueError("At least 999 planned trials required")
    values = list(null_maxima)
    if len(values) != planned_trials:
        raise ValueError("Incomplete ensemble")
    if not math.isfinite(observed) or any(not math.isfinite(x) for x in values):
        raise ValueError("Invalid statistic")
    exceedances = sum(x >= observed for x in values)
    return dict(exceedances=exceedances, trials=planned_trials,
                conditional_rank=(1+exceedances)/(1+planned_trials),
                resolution=1/(1+planned_trials), calibrated_fap=False)

def self_test():
    assert conditional_rank(2,[1]*999,999)["conditional_rank"] == .001
    assert conditional_rank(2,[2]*999,999)["conditional_rank"] == 1
    assert conditional_rank(2,[1]*998+[2],999)["conditional_rank"] == .002
    for values in ([1]*998,[1]*998+[float("nan")]):
        try:
            conditional_rank(2,values,999)
        except ValueError:
            pass
        else:
            raise AssertionError("Invalid ensemble accepted")

if __name__ == "__main__":
    self_test()
