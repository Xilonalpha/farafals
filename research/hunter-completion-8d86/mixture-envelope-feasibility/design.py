"""Prospective mathematical feasibility only. No astronomical inputs or FAP activation."""
import json, math, itertools
from pathlib import Path
from fractions import Fraction as F
import numpy as np
from scipy.stats import beta, binom
from scipy.special import logsumexp
D=Path(__file__).resolve().parent
# Original target and one-sided confidence are unaltered. Equal split is a
# hypothetical joint-confidence allocation to two uncertain bounds; NOT adopted.
ALPHA=0.025; DELTA=ALPHA/2; TARGET=0.01

def upper(k,n):
 return 1. if k==n else float(beta.ppf(1-DELTA,k+1,n-k))
def lower(k,n):
 return 0. if k==0 else float(beta.ppf(DELTA,k,n-k+1))
def log_binom_cdf(k,n,p):
 if p==0:return 0.
 if p==1:return 0. if k==n else -math.inf
 # Independent recurrence of binomial coefficients using math.lgamma.
 z=[math.lgamma(n+1)-math.lgamma(j+1)-math.lgamma(n-j+1)+j*math.log(p)+(n-j)*math.log1p(-p) for j in range(k+1)]
 m=max(z);return m+math.log(math.fsum(math.exp(v-m) for v in z))
def verify_upper(k,n,u):
 if k<n:
  assert abs(log_binom_cdf(k,n,u)-math.log(DELTA))<1e-8

def verify_lower(k,n,l):
 if k>0:
  # symmetry: P_p(X>=k)=P_(1-p)(n-X<=n-k).
  assert abs(log_binom_cdf(n-k,n,1-l)-math.log(DELTA))<1e-8

def min_certified(n,p):
 if p>1 or lower(n,n)<p:return None
 a,b=1,n
 while a<b:
  m=(a+b)//2
  if lower(m,n)>=p:b=m
  else:a=m+1
 l=lower(a,n);verify_lower(a,n,l);assert a==1 or lower(a-1,n)<p
 return {'audited':n,'minimum_certified_null':a,'lower_prevalence':l}
# Complete independent hypothetical mixture units; unknowns counted as worst
# case exceedances only for this fixed threshold bound. They are NOT scored.
rows=[]
for n in [10000,12000]:
 for k in [0,1,9,22,44,98]:
  u=upper(k,n);verify_upper(k,n,u);prevalence=u/TARGET
  rows.append({'mixture_n':n,'worst_case_exceedances_k':k,'mixture_tail_upper_98_75pct':u,'required_null_prevalence_lower':prevalence,'hypothetical_audits':[min_certified(m,prevalence) for m in (50,100,300,1000)]})
# Design-only scalar order-statistic tolerance bound. r=k+1 is the
# ascending-inclusive rank resolution at a prespecified r-th largest
# calibration cutoff. For a fixed independently certified L, continuous
# G-tail of the cutoff is Beta(r,n-r+1); ties only make strict exceedance
# conservative. For vector min-rank, this scalar characterization is NOT used.
rank_budget=[]
for n in (10000,12000):
 for L in (.05,.10,.25,.50,.75,1.):
  if upper(0,n)>L*TARGET:k=None
  else:
   a,b=0,n
   while a+1<b:
    m=(a+b)//2
    if upper(m,n)<=L*TARGET:a=m
    else:b=m
   k=a;verify_upper(k,n,upper(k,n));assert k==n or upper(k+1,n)>L*TARGET
  rank_budget.append({'mixture_n':n,'certified_prevalence_lower_design':L,'maximum_fixed_threshold_worst_case_exceedances':k,'scalar_tolerance_rth_largest_cutoff':None if k is None else k+1,'upper_mixture_tail':None if k is None else upper(k,n)})
# Exact rational theorem exercise: enumerate all 3-score distributions with
# mass denominator 4, every null and contaminant direction, mixture weights
# 1/4,1/2,3/4,1, observed inclusive rank for n=1..12. No synthetic photometry.
vectors=[tuple(F(x,4) for x in (a,b,4-a-b)) for a in range(5) for b in range(5-a)]
checks=0;worst=F(0);no_correction_counterexample=None
for p0,p1,pi,n in itertools.product(vectors,vectors,[F(1,4),F(1,2),F(3,4),F(1)],range(1,13)):
 M=tuple(pi*a+(1-pi)*b for a,b in zip(p0,p1));assert sum(M)==1
 # P(rank <= r) under exact independent scores from the supplied mixture.
 def rank_cdf(test,r):
  return sum((test[s]*sum(F(math.comb(n,j))*sum(M[s:])**j*(1-sum(M[s:]))**(n-j) for j in range(r)) for s in range(3)),F(0))
 for r in range(1,n+1):
  # For p_mix <= r/(n+1), the null probability is at most that divided by pi.
  nominal=F(r,n+1);mixcdf=rank_cdf(M,r);nullcdf=rank_cdf(p0,r);assert mixcdf<=nominal and pi*nullcdf<=mixcdf
  bound=min(F(1),nominal/pi);assert nullcdf<=bound;worst=max(worst,nullcdf-bound);checks+=1
  if no_correction_counterexample is None and nullcdf>nominal:
   no_correction_counterexample={'null':[str(x) for x in p0],'contaminant':[str(x) for x in p1],'mixture_null_prevalence':str(pi),'n':n,'rank_cutoff':r,'uncorrected_nominal':str(nominal),'actual_exact_null_rejection':str(nullcdf),'corrected_bound':str(bound)}
assert no_correction_counterexample is not None
# Same dominance argument applies to a full, predeclared vector of lane maxima.
# Use a typed structural bottom (0,0) and finite scores (1,x); never encode
# an unknown lane as bottom. Three deliberately discordant finite vector types.
lanes=[((1,2),(0,0)),((0,0),(1,3)),((1,1),(1,1))]
def vector_rank_counts(counts, test):
 c=list(counts);c[test]+=1;m=sum(c)
 # Each state's within-lane rank includes all ties and duplicate draws.
 r=[min(sum(c[j] for j in range(3) if lanes[j][l]>=lanes[i][l]) for l in range(2)) for i in range(3)]
 return sum(c[j] for j in range(3) if r[j]<=r[test])
vector_checks=0
for p0,p1,pi,n in itertools.product(vectors,vectors,[F(1,4),F(1,2),F(3,4),F(1)],range(1,5)):
 M=tuple(pi*a+(1-pi)*b for a,b in zip(p0,p1));m=n+1
 mix=[F(0)]*m;null=[F(0)]*m
 for a in range(n+1):
  for b in range(n-a+1):
   c=n-a-b;counts=(a,b,c);w=F(math.comb(n,a)*math.comb(n-a,b))*M[0]**a*M[1]**b*M[2]**c
   for j in range(3):
    g=vector_rank_counts(counts,j);mix[g-1]+=w*M[j];null[g-1]+=w*p0[j]
 assert sum(mix)==sum(null)==1
 for k in range(1,m+1):
  u=F(k,m);mc=sum(mix[:k]);nc=sum(null[:k]);assert mc<=u and pi*nc<=mc and nc<=min(F(1),u/pi);vector_checks+=1
# At the actual target level, low-score contaminants can invalidate a naive
# mixture rank severely. Null score always 1; contaminant always 0.
low_alpha_probability=F(99,100)**99
assert low_alpha_probability>F(1,100)
sharp_low_alpha={'mixture_null_prevalence':'1/100','calibration_n':99,'rank_cutoff':1,
 'naive_nominal':'1/100','exact_null_rejection_probability':float(low_alpha_probability),
 'exact_expression':'(99/100)^99','corrected_minimal_p':'1'}
# Current scoped archive cannot contribute to this complete-family bound.
current={'reference_n':10000,'scoped_complete':9978,'scoped_unknown':22,'scoped_positive':0,'whole_family_complete_certified':0,'whole_family_unknown':10000,'certified_independent_nulls':0,'any_achieved_FAP':None,'reason':'No demonstrated representative independent whole-family mixture sample or rigorously certified null prevalence.'}
result={'scope':'MATHEMATICAL_FEASIBILITY_ONLY_UNADOPTED_NO_ASTRONOMICAL_FAP','target':TARGET,'combined_one_sided_confidence':1-ALPHA,'hypothetical_each_bound_confidence':1-DELTA,'current_evidence':current,'design_rows':rows,'rank_budget_design':rank_budget,'exact_discrete_rank_checks':checks,'exact_synchronized_vector_rank_checks':vector_checks,'maximum_bound_violation':str(worst),'uncorrected_exact_counterexample':no_correction_counterexample,'low_alpha_naive_rank_counterexample':sharp_low_alpha,'fap':None,'calibrationEligible':False,'protectedAccess':False}
b=(json.dumps(result,sort_keys=True,indent=2,allow_nan=False)+'\n').encode();o=D/'RESULT.json';assert not o.exists() or o.read_bytes()==b;o.write_bytes(b)
print('exact finite checks',checks,'counterexample',no_correction_counterexample);print('n,k,minimum pi, audit100, audit300');
for r in rows:print(r['mixture_n'],r['worst_case_exceedances_k'],round(r['required_null_prevalence_lower']*100,4),r['hypothetical_audits'][1],r['hypothetical_audits'][2])
