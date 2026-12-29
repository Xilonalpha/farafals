"""Research design calculations only. No estimator is exposed to Hunter."""
import hashlib,json,math,sys
from pathlib import Path
from scipy.stats import beta
p=Path(sys.argv[1]); plan=p/'PLAN.json'
assert hashlib.sha256(plan.read_bytes()).hexdigest()=='5a7e689f16c9c54c7c33c3892635626eff00a822a0a78f2bc285d2f127f489f0'
def cdf(n,k,p):
 assert 0<=k<=n and 0<=p<=1
 if p==0:return 1.
 if p==1:return float(k==n)
 # Independent log-probability sum; no scipy in inversion.
 logp=math.log(p);logq=math.log1p(-p)
 terms=[math.lgamma(n+1)-math.lgamma(j+1)-math.lgamma(n-j+1)+j*logp+(n-j)*logq for j in range(k+1)]
 m=max(terms)
 return math.exp(m)*math.fsum(math.exp(t-m) for t in terms)
def upper(n,k,alpha):
 if k==n:return 1.
 if k==0:return -math.expm1(math.log(alpha)/n)
 lo,hi=0.,1.
 for _ in range(75):
  mid=lo+(hi-lo)/2
  if cdf(n,k,mid)>alpha:lo=mid
  else:hi=mid
 return (hi+lo)/2
def required(alpha,f,threshold=.01):
 # f lower bound on null prevalence, mixed independent iid targets.
 n=math.ceil(math.log(alpha)/math.log1p(-f*threshold))
 assert (n-1)*math.log1p(-f*threshold)>math.log(alpha) and n*math.log1p(-f*threshold)<=math.log(alpha)
 return n
def fixed_subset_required(alpha,f,threshold=.01):
 m=required(alpha,1.,threshold)
 # deterministic cap floor; at least floor(f*n) independent true nulls.
 n=math.ceil(m/f)
 assert math.floor(f*n)>=m and math.floor(f*(n-1))<m
 return n
rows=[]; parity=[]
for n,k,label in [(233,0,'OBSERVED_GEOMETRY_UPPER_HYPOTHETICAL_ZERO'),(880,0,'FULL_ARCHIVE_GEOMETRY_UPPER_HYPOTHETICAL_ZERO'),(9978,0,'HISTORICAL_COMPLETE_HYPOTHETICAL_INDEPENDENT_ZERO'),(10000,22,'HISTORICAL_WORST_CASE_MISSING_AS_POSITIVE_HYPOTHETICAL_INDEPENDENCE'),(10000,0,'FROZEN_SIZE_HYPOTHETICAL_ZERO')]:
 for alpha,kind in [(.025,'DETERMINISTIC_NULL_PREVALENCE_LOWER'),(.0125,'BONFERRONI_WITH_EXTERNAL_PREVALENCE_BOUND')]:
  u=upper(n,k,alpha); s=float(beta.ppf(1-alpha,k+1,n-k)); err=abs(s-u);assert err<2e-13
  parity.append(err);f=u/.01
  rows.append({'scope':label,'n_hypothetical':n,'exceedance_count_hypothetical':k,'alpha_rate':alpha,'confidence_design':kind,'mixed_rate_upper_conditional':u,'min_null_prevalence_for_one_percent':f if f<=1 else None,'possible_at_one_percent_even_if_all_null':f<=1,'max_non_null_prevalence_for_one_percent':max(0.,1-f) if f<=1 else None})
design=[]
for alpha in (.025,.0125):
 for f in (1.,.9,.75,.5,.25,.1):
  design.append({'alpha_rate':alpha,'null_prevalence_lower_hypothetical':f,'minimum_iid_mixed_zero_exceedance_units':required(alpha,f),'minimum_fixed_independent_null_subset_zero_exceedance_units':fixed_subset_required(alpha,f)})
# Sharpness: for observed mixed rate r, choose contaminant rate=0 and q=r/f if attainable,
# otherwise q=1 and contaminant rate=(r-f)/(1-f). Check endpoints and reconstruction.
sharpness=0
for f in (.1,.25,.5,.75,.9,1.):
 for r in (0.,.0004,.0035,.01,.5,.9,1.):
  q=min(1.,r/f);c=(r-f*q)/(1-f) if f<1 else 0
  assert -1e-14<=c<=1+1e-14 and abs(f*q+(1-f)*c-r)<1e-14
  sharpness+=1
# Completely shared Bernoulli event has P(all zero)=1-p, no gain as n increases.
arbitrary_dependence_counterexample={'marginal_rate_hypothetical':.01,'all_zero_prob_any_n':.99,'one_sided_97_5_upper_after_all_zero':.975}
out={'scope':'CONDITIONAL_DESIGN_ONLY_NOT_CALIBRATION','plan_sha256':hashlib.sha256(plan.read_bytes()).hexdigest(),'scenarios':rows,'minimum_sample_design':design,'independent_numerical_parity_cases':len(parity),'max_abs_independent_beta_inversion_error':max(parity),'sharpness_constructed_cases':sharpness,'arbitrary_dependence_counterexample':arbitrary_dependence_counterexample,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
