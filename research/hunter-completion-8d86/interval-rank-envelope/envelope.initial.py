"""Conservative synchronized rank enclosure for exact mathematical mechanics only.
This does not certify the existence of any astronomical null orbit or score lane.
"""
from itertools import product
import json,sys,hashlib,pathlib
if not __debug__:raise RuntimeError('Assertions required')
BOTTOM=(1,0);NEG_INF=(0,0);POS_INF=(3,0)
def point(x):
 if type(x) is not int:raise ValueError('EXACT_INTEGER_MECHANICS_ONLY')
 return (2,x)
def interval(lo,hi):
 if lo>hi:raise ValueError('REVERSED_INTERVAL')
 return lo,hi
ABSENT=interval(BOTTOM,BOTTOM); UNKNOWN=interval(NEG_INF,POS_INF)
def enclosure(rows,scope='SYNTHETIC_EXACT_ORBIT_MECHANICS'):
 if scope!='SYNTHETIC_EXACT_ORBIT_MECHANICS':raise ValueError('ASTRONOMICAL_ORBIT_NOT_CERTIFIED')
 if len(rows)<2 or not rows[0] or any(len(r)!=len(rows[0]) for r in rows):raise ValueError('INCOMPLETE_MATRIX')
 n=len(rows);k=len(rows[0]);L=[];U=[]
 for row in rows:
  for lo,hi in row:
   for endpoint in (lo,hi):
    if endpoint not in (NEG_INF,BOTTOM,POS_INF) and not (type(endpoint) is tuple and len(endpoint)==2 and endpoint[0]==2 and type(endpoint[1]) is int):raise ValueError('UNRESOLVED_BOUND')
   if lo>hi:raise ValueError('REVERSED_INTERVAL')
 for i in range(n):
  lr=[];ur=[]
  for l in range(k):
   lo,hi=rows[i][l];lr.append(1+sum(rows[j][l][0]>=hi for j in range(n) if j!=i));ur.append(1+sum(rows[j][l][1]>=lo for j in range(n) if j!=i))
  L.append(min(lr));U.append(min(ur))
 low=[1+sum(U[j]<=L[i] for j in range(n) if j!=i) for i in range(n)];high=[1+sum(L[j]<=U[i] for j in range(n) if j!=i) for i in range(n)]
 assert all(1<=l<=u<=n for l,u in zip(low,high));return low,high

def exact(rows):
 n=len(rows);k=len(rows[0]);r=[min(sum(rows[j][l]>=rows[i][l] for j in range(n)) for l in range(k)) for i in range(n)]
 return [sum(x<=v for x in r) for v in r]

def group_test():
 # 6 closed intervals in the finite 0/1/2 domain, containing 10 value-interval pairs.
 xs=[point(i) for i in range(3)];ins=[(a,b) for a in xs for b in xs if a<=b]
 choices={x:[(a,b) for a,b in ins if a<=x<=b] for x in xs}
 # Each interval matrix can be reused for all its exact completions.
 intervals_checked=0;completions=0;anchors=0;complete_equality=0;loose_upper=0
 for flat in product(ins,repeat=6):
  rows=[flat[0:2],flat[2:4],flat[4:6]];lo,hi=enclosure(rows);intervals_checked+=1
  vals=[[x for x in xs if a<=x<=b] for a,b in flat];actual_hi=[0]*3
  for vv in product(*vals):
   ex=exact([vv[0:2],vv[2:4],vv[4:6]])
   assert all(l<=v<=u for l,v,u in zip(lo,ex,hi));completions+=1;anchors+=3
   # Inclusive rank exact complete data control; no assumption about missing pattern.
   assert all(sum(v<=cutoff for v in ex)<=cutoff for cutoff in range(1,4))
   actual_hi=[max(a,b) for a,b in zip(actual_hi,ex)]
   if all(a==b for a,b in flat):assert lo==ex==hi;complete_equality+=1
  loose_upper+=sum(a<b for a,b in zip(actual_hi,hi))
 assert intervals_checked==6**6 and completions==10**6 and complete_equality==3**6
 special=[]
 for name,rows,expected in [
  ('all_unknown',[[UNKNOWN],[UNKNOWN],[UNKNOWN]],([1,1,1],[3,3,3])),
  ('verified_structural_bottom_distinct_from_zero',[[ABSENT],[(point(0),point(0))],[(point(1),point(1))]],([3,2,1],[3,2,1])),
  ('known_anchor_top_with_one_unknown_control', [[(point(2),point(2))],[(point(0),point(0))],[UNKNOWN]],([1,2,1],[3,3,3])),
 ]:
  actual=enclosure(rows);special.append({'kind':name,'lower':actual[0],'upper':actual[1]})
  if name!='known_anchor_top_with_one_unknown_control':assert actual==expected
 # Check unknown entry with a family of fixed, otherwise known lanes: no fabricated bottom.
 for rows in ([[UNKNOWN,ABSENT],[ABSENT,UNKNOWN],[UNKNOWN,UNKNOWN]],):
  lo,hi=enclosure(rows);assert all(1<=l<=u<=3 for l,u in zip(lo,hi))
 errors=[]
 for name,rows,scope in [('reversed',[[((2,2),(2,0))],[ABSENT]],'SYNTHETIC_EXACT_ORBIT_MECHANICS'),('malformed',[[((8,0),(8,0))],[ABSENT]],'SYNTHETIC_EXACT_ORBIT_MECHANICS'),('absent_lane',[[ABSENT],[ABSENT,UNKNOWN]],'SYNTHETIC_EXACT_ORBIT_MECHANICS'),('actual_unverified',[[UNKNOWN],[ABSENT]],'ACTUAL_HUNTER_RECEIPT')]:
  try:enclosure(rows,scope)
  except ValueError as e:errors.append([name,str(e)])
  else:raise AssertionError(name)
 return dict(scope='EXACT_MATHEMATICAL_MECHANICS_NOT_ASTRONOMICAL_CALIBRATION',interval_matrices=intervals_checked,complete_matrix_completions=completions,anchor_checks=anchors,complete_matrix_exact_equality=complete_equality,upper_bounds_not_sharp_anchor_cases=loose_upper,special_cases=special,rejected=errors,calibrationEligible=False,FAP=None,protectedAccess=False)
if __name__=='__main__':
 plan=pathlib.Path(__file__).with_name('PLAN.json').read_bytes();assert hashlib.sha256(plan).hexdigest()=='5389a53a37941be810d182d6485770b513583cace0dadb612203be0da6dd2f30'
 out=group_test();out['plan_sha256']=hashlib.sha256(plan).hexdigest();print(json.dumps(out,indent=2,sort_keys=True))
