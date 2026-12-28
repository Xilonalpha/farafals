"""Reproduce bounds from published aggregate counts, never infer target identity."""
from fractions import Fraction
import json

n = 177850
sector_counts = (170634, 102457, 166, 38124)
# Conditional on one curve per unique star per sector, as assumed by Table 1's
# target/sector interpretation. Entries index nonempty sector subsets 1..15.
witnesses = {
    "minimum_multisector_and_pair_14_15": [75393,7216,56951,0,0,0,166,0,0,0,38124,0,0,0,0],
    "maximum_multisector": [37103,7216,95241,0,166,0,0,0,38124,0,0,0,0,0,0],
    "maximum_pair_14_15": [68177,0,71383,0,0,0,166,7216,0,0,30908,0,0,0,0],
}
def counts(w):
    assert len(w)==15 and all(isinstance(x,int) and x>=0 for x in w)
    assert sum(w)==n
    assert tuple(sum(x for k,x in enumerate(w,1) if k&(1<<i)) for i in range(4))==sector_counts
    return {"multisector":sum(x for k,x in enumerate(w,1) if k.bit_count()>=2),
            "pair_14_15":sum(x for k,x in enumerate(w,1) if k&3==3)}
checked = {k:counts(w) for k,w in witnesses.items()}
lo = sector_counts[0]+sector_counts[1]-n
hi = sum(sector_counts)-n
assert checked["minimum_multisector_and_pair_14_15"] == {"multisector":lo,"pair_14_15":lo}
assert checked["maximum_multisector"]["multisector"]==hi
assert checked["maximum_pair_14_15"]["pair_14_15"]==min(sector_counts[:2])
rows = {"all":(72886,72727,159),"high_snr_short":(8991,8989,65),
        "bright_high_snr_short":(1358,1357,10),"dim_high_snr_short":(7633,7632,55)}
out={"source":"Dallas et al. 2026, tables 1 and 3, arXiv:2610.32949v1",
     "conditional_unique_target_sector":[*sector_counts],
     "distinct_targets":n,"total_curves":sum(sector_counts),
     "multisector_sharp_aggregate_bounds":[lo,hi],
     "pair_14_15_sharp_aggregate_bounds":[lo,min(sector_counts[:2])],
     "integer_feasibility_witnesses":witnesses,"witness_results":checked,
     "table3_arithmetic":{name:{"remaining_from_effectiveness_counts":a-b,
                                   "remaining_reported_per_lc":c,"difference":c-(a-b)} for name,(a,b,c) in rows.items()},
     "historical_native_spoc_drn23":{"searched_multisector":17423,"targets_with_tce":1158,
                                      "searched_without_tce":17423-1158},
     "actual_new_hunter_eligible_nulls":0,
     "scope":"PUBLISHED_AGGREGATE_FEASIBILITY_ONLY_NOT_NULL_NOT_FAP"}
print(json.dumps(out,indent=2,sort_keys=True))
