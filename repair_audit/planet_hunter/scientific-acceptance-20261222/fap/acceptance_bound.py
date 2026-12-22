"""Audit-only design arithmetic; no operational FAP assignment.
Execute against existing strict_fap_stages and fap_marginal_gate, preserving their
requirements. Hypothetical limits are labelled; actual engineering controls
are unadjudicated and must not enter reference/validation.
"""
import json,sys,math,pathlib
from scipy.stats import binom
repo=pathlib.Path(sys.argv[1])
sys.path.insert(0,str(repo/'repair_audit/residual_replay'))
from fap_marginal_gate import upper_iid
from strict_fap_stages import plan,assess_strict
alpha=.05
def min_zero(cap,a):
 n=math.ceil(math.log(a)/math.log1p(-cap))
 assert upper_iid(0,n,alpha=a,valid_design=True)<=cap and upper_iid(0,n-1,alpha=a,valid_design=True)>cap
 return n
def min_n_for_x(x,cap,a):
 lo=x;hi=max(x+1,min_zero(cap,a))
 while binom.cdf(x,hi,cap)>a:hi*=2
 while lo+1<hi:
  m=(lo+hi)//2
  if binom.cdf(x,m,cap)<=a:hi=m
  else:lo=m
 return hi
def rank_floor(n):return 1/(n+1)
data={
 'scope':'design-only calculations; examples not observations or calibrated probabilities',
 'actual_adjudicated_independent_nulls':0,
 'actual_iid_upper':upper_iid(0,0,valid_design=False),
 'actual_release_threshold_pass':False,
 'actual_strict_1pct_status':assess_strict({}, {}, stage='1pct')['status'],
 'future_prespecified_strict_design':{k:plan(k) for k in ['1pct','0p1pct']},
 'hypothetical_zero_alarm_bound_if_3_genuinely_independent_adjudicated_nulls':upper_iid(0,3,valid_design=True),
 'hypothetical_zero_alarm_bound_if_3_nulls_at_97p5':upper_iid(0,3,alpha=.025,valid_design=True),
 'rank_floor_if_3_exchangeable_targets':rank_floor(3),
 'hypothetical_minimum_validation_for_counts':[
  {'target_cap':cap,'alpha':a,'observed_alarms_or_unresolved':x,'minimum_independent_eligible_units':min_n_for_x(x,cap,a)}
  for cap in [.01,.001] for a in [.05,.025] for x in [0,1,2,5]],
 'hypothetical_contamination_bound':[
  {'known_upper_signal_contamination_pi':pi,'require_upper_observed_event_rate_at_most':.01*(1-pi),
   'zero_alarm_design_minimum_n_95':min_zero(.01*(1-pi),.05)}
  for pi in [0,.01,.05,.10,.20]],
 'survey_familywise_bound_from_valid_marginal_p_only':[
  {'number_prespecified_targets':m,'bonferroni_per_target_alpha':.01/m,
   'rank_reference_minimum_for_any_rejection_at_bonferroni':math.ceil(m/.01)-1}
  for m in [1,10,100,1000]]
}
print(json.dumps(data,indent=2,allow_nan=False))
