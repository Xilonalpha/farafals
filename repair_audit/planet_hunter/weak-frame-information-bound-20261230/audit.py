"""Exact zero-exceedance hypothetical information limit, no observations used."""
import json,decimal,hashlib,pathlib
from fractions import Fraction
P=pathlib.Path(__file__).parent
raw=(P/'PLAN.json').read_bytes(); plan=json.loads(raw)
# P(X=0 | p=0.01) = 0.99**n. Exact integer check.
n=1
while 40*99**n>100**n: n+=1
assert n==368 and 40*99**(n-1)>100**(n-1)
decimal.getcontext().prec=60
D=decimal.Decimal; alpha=D(1)/40
def upper(k):
 return D(1)-(alpha.ln()/D(k)).exp()
rows={}
for key,k in plan['capacities'].items():
 v=upper(k)
 # Cross-check using integer criterion rather than rounding.
 assert (v<=D('.01'))==(40*99**k<=100**k)
 rows[key]={'hypothetical_units':k,'zero_exceedance_one_sided_upper_bound_pct':str((v*100).quantize(D('.000001'))),'shortfall_under_independent_zero_exceedance_design':max(0,n-k)}
print(json.dumps({'plan_sha256':hashlib.sha256(raw).hexdigest(),'minimum_independent_bernoulli_zero_exceedance_units':n,'capacities':rows,'actual_independent_certified_units':0,'actual_FAP':None,'actual_FPP':None,'actual_NFPP':None,'not_a_change_to_original_10000_calibration_protocol':True},indent=2,sort_keys=True))
