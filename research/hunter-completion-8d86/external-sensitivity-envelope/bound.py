"""Exact prevalence bound mechanics, not astronomical null certification."""
from fractions import Fraction as F
import json,hashlib,pathlib

def prob_lower(c,d):
 c,d=F(c),F(d)
 if not 0<=c<=1 or not 0<=d<1:raise ValueError('INVALID_OR_EMPTY_NEGATIVE_POPULATION')
 if c==0:return F(0)
 return max(F(0),(c-d)/(c*(1-d)))
def finite_lower(c,n,k):
 c=F(c)
 if not 0<c<=1 or not 0<=k<n:raise ValueError('INVALID_OR_EMPTY_NEGATIVE_POPULATION')
 M=min(n,k//c)
 return F(n-k-(M-k),n-k)
def required_c(d,L):
 d,L=F(d),F(L)
 if not 0<d<1 or not 0<=L<=1:raise ValueError('INVALID')
 return d/(1-L*(1-d))

def check():
 cs=[F(1,20),F(1,10),F(1,4),F(1,2),F(3,4),F(9,10),F(1)];nt=0;cells=0;worst_gap=F(0)
 for n in range(1,26):
  for k in range(n):
   for c in cs:
    best=F(1);m0=None
    for M in range(n+1):
     for H in range(min(M,k)+1):
      if M-H>n-k or H<c*M:continue
      L=F(n-k-(M-H),n-k);cells+=1;assert L>=prob_lower(c,F(k,n));assert L>=finite_lower(c,n,k)
      if L<=best:best=L;m0=(M,H)
    f=finite_lower(c,n,k);assert best==f and m0 is not None
    # explicit extremal table has all external detections among non-nulls
    M=min(n,k//c);H=k;assert H<=M and H>=c*M and M-H<=n-k and F(n-M,n-k)==f
    worst_gap=max(worst_gap,f-prob_lower(c,F(k,n)));nt+=1
 # Public literature aggregate, not a population-wide sensitivity bound.
 d=F(7572,185422)
 req=[F(43810667,10**9),F(1,20),F(1,10),F(1,4),F(1,2),F(3,4),F(9,10),F(1)]
 return dict(scope='EXACT_FEASIBILITY_NOT_FAP',checked_n_k_c=nt,integer_tables_checked=cells,all_finite_bounds_attained=True,largest_finite_continuous_gap=str(worst_gap),published_external_aggregate={'all_targets':185422,'KOI_hosts':7572,'no_KOI_hosts':177850,'observed_fraction':str(d),'fraction_decimal':float(d),'certified_detection_sensitivity_lower':None,'certified_null_prevalence_lower':None},conditional_design_only=[{'required_null_fraction':float(L),'external_sensitivity_lower_required':float(required_c(d,L)),'exact':str(required_c(d,L))} for L in req],actual_qualified_nulls=0,actual_fap=None,protectedAccess=False,protocolChange=False)
if __name__=='__main__':
 p=pathlib.Path(__file__).with_name('PLAN.json').read_bytes();assert hashlib.sha256(p).hexdigest()=='f5b0cd5f54aad7c251509013b4bd72576a3b8e6bbc22931ce48efacb4725815f'
 z=check();z['plan_sha256']=hashlib.sha256(p).hexdigest();print(json.dumps(z,indent=2,sort_keys=True))
