"""Independent exact rational oracle, exhaustive across all admissible M,
including non-plateau endpoints. No astronomical outcomes loaded."""
from fractions import Fraction
from math import comb
from pathlib import Path
import json
from functools import lru_cache
def C(n,k):return comb(n,k) if 0<=k<=n else 0
def cdf(M,K,m,x):
 # sample m from M, not K from M as Kotlin does
 # use exact combinatorial identity for zero counts and independent
 # integer hypergeometric probability for general observed x.
 if x==0:return Fraction(C(M-K,m),C(M,m))
 return Fraction(sum(C(K,j)*C(M-K,m-j) for j in range(max(0,m-(M-K)),min(x,m,K)+1)),C(M,m))
@lru_cache(maxsize=None)
def worst(N,m,x):
 # no plateau shortcut; evaluate every possible actual number of nulls.
 best=Fraction(-1);w=None
 for M in range(m,N+1):
  K=(M+99)//100
  p=cdf(M,K,m,x)
  if p>best:best=p;w=(M,K)
 return w,best
p=Path(__file__).parent
rows=[];tested=0
for l in (p/'KOTLIN.tsv').read_text().splitlines():
 v=l.split('\t')
 if v[0]=='EXHAUSTIVE_SMALL_FRAMES':assert int(v[1])==5712;small=int(v[1]);continue
 if v[0]=='MIN':
  N,m,bM,bK=map(int,v[1:5]);b=v[5];aM,aK=map(int,v[6:8]);a=Fraction(v[8])
  w,z=worst(N,m,0);assert z==a and w==(aM,aK) and z<=Fraction(1,40)
  if m>1:
   w,z=worst(N,m-1,0);assert z==Fraction(b) and w==(bM,bK) and z>Fraction(1,40)
  rows.append(dict(frame_upper_size=N,minimum_certified_null_draws_hypothetical_zero=m,worst_null_count=aM,worst_event_count=aK,worst_tail_at_minimum=float(a),worst_tail_before=float(Fraction(b)) if b!='NA' else None))
  tested+=1
 else:
  assert v[0]=='TAIL';N,m,x,M,K=map(int,v[1:6]);w,z=worst(N,m,x);assert w==(M,K) and z==Fraction(v[6]);tested+=1
print(json.dumps(dict(scope='CONDITIONAL_FINITE_FRAME_DESIGN_ONLY_NOT_CALIBRATED_FAP',exact_kotlin_small_frame_cases=small,independent_full_population_size_enumeration_checks=tested,design_examples=rows,certified_nulls=0,actual_fap=None,actual_fpp=None,actual_nfpp=None,protected_data_accessed=False),indent=2,sort_keys=True))
