#!/usr/bin/env python3
from fractions import Fraction as F
import itertools,json
intervals=[(x,y) for x in range(4) for y in range(x,4)]
boxes=rejected=points=counter=0
for t,n,o in itertools.product(intervals,repeat=3):
    if t[0]+n[0]+o[0]==0:rejected+=1;continue
    extrema=[F(n[0]+o[0],t[1]+n[0]+o[0]), F(n[1]+o[1],t[0]+n[1]+o[1]), F(n[0],t[1]+n[0]+o[1]), F(n[1],t[0]+n[1]+o[0])]
    values=[(F(b+c,a+b+c),F(b,a+b+c)) for a,b,c in itertools.product(*[range(lo,hi+1) for lo,hi in (t,n,o)])]
    points+=len(values);boxes+=1
    assert extrema==[min(x[0] for x in values),max(x[0] for x in values),min(x[1] for x in values),max(x[1] for x in values)]
    if F(n[1],t[0]+n[1]+o[1])<extrema[3]:counter+=1
    assert extrema[2]<=extrema[0] and extrema[3]<=extrema[1]
print(json.dumps({'synthetic_boxes_checked':boxes,'zero_lower_normalization_rejected':rejected,'integer_points_checked':points,'wrong_nfpp_upper_counterexamples':counter,'synthetic_counterexample_correct_upper':'3/13','synthetic_counterexample_wrong_upper':'3/113','actual_fap':None,'actual_fpp':None,'actual_nfpp':None,'actual_deb_certified_marginal_evidence_interval':False,'scope':'EXACT_ENVELOPE_ORACLE_NOT_CALIBRATION'},sort_keys=True,indent=2))
