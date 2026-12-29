"""Research-only set-valued rank mechanics. No certified astronomical orbit."""
import hashlib,itertools,json,math,sys
from pathlib import Path
SCOPE='SYNTHETIC_EXACT_ORBIT_MECHANICS'
ABSENT=('VERIFIED_STRUCTURAL_ABSENCE',())
def finite(*points):return ('FINITE_ROUTE_SET',tuple(tuple(v) for v in points))
def dominates(a,b):return all(x>=y for x,y in zip(a,b))
def frontier(v):
 return tuple(x for x in v if not any(dominates(y,x) and any(a>b for a,b in zip(y,x)) for y in v))
def rank(rows,dims,scope):
 if scope!=SCOPE:raise ValueError('ASTRONOMICAL_ORBIT_NOT_CERTIFIED')
 if not dims or any(type(d) is not int or d<=0 for d in dims) or len(rows)<2 or any(len(row)!=len(dims) for row in rows):raise ValueError('INCOMPLETE_LANES')
 for row in rows:
  for lane,d in zip(row,dims):
   if lane==ABSENT:continue
   if len(lane)!=2 or lane[0]!='FINITE_ROUTE_SET' or not lane[1]:raise ValueError('UNRESOLVED_LANE')
   if any(len(v)!=d or any(type(q) not in (int,float) or not math.isfinite(q) for q in v) for v in lane[1]):raise ValueError('INVALID_ROUTE_VECTOR')
 if all(lane==ABSENT for row in rows for lane in row):raise ValueError('NO_FINITE_LANES')
 m=len(rows); minima=[]
 for row in rows:
  best=m
  for l,lane in enumerate(row):
   if lane==ABSENT:continue
   for x in lane[1]:
    hits=sum(other[l]!=ABSENT and any(dominates(y,x) for y in other[l][1]) for other in rows)
    assert 1<=hits<=m;best=min(best,hits)
  minima.append(best)
 return minima,[sum(x<=v for x in minima) for v in minima]
def check_rank_property(r):
 for k in range(1,len(r)+1):assert sum(x<=k for x in r)<=k
def run():
 digest=hashlib.sha256();perms=list(itertools.permutations(range(3)));tested=0;perm_checks=0;prune_checks=0;scalar_checks=0;rejected=0
 choices=[ABSENT,finite((0,1)),finite((1,0)),finite((0,1),(1,0))]
 for ix in itertools.product(range(4),repeat=6):
  rows=[tuple(choices[j] for j in ix[i:i+2]) for i in range(0,6,2)]
  if not any(ix):
   try:rank(rows,[2,2],SCOPE)
   except ValueError as e:assert str(e)=='NO_FINITE_LANES';rejected+=1
   else:raise AssertionError
   continue
  s,r=rank(rows,[2,2],SCOPE);check_rank_property(r);tested+=1
  digest.update((','.join(map(str,ix))+'|'+','.join(map(str,s))+'|'+','.join(map(str,r))+'\n').encode())
  for perm in perms:
   a,b=rank([rows[j] for j in perm],[2,2],SCOPE);assert a==[s[j] for j in perm] and b==[r[j] for j in perm];perm_checks+=1
  # Add a deliberately dominated synthetic route to every finite lane.
  expanded=[tuple(l if l==ABSENT else finite(*l[1],(-1,-1)) for l in row) for row in rows]
  reduced=[tuple(l if l==ABSENT else finite(*frontier(l[1])) for l in row) for row in expanded]
  assert rank(expanded,[2,2],SCOPE)==rank(reduced,[2,2],SCOPE)==(s,r);prune_checks+=1
  # Scalar singleton special case: direct inclusive rank of each fixed lane;
  # structural absence is -infinity. Equivalent to the prior synchronized rank.
  sc=[ABSENT,finite((0,)),finite((1,)),finite((2,))]
  sr=[tuple(sc[j] for j in ix[i:i+2]) for i in range(0,6,2)]
  def value(l):return -math.inf if l==ABSENT else l[1][0][0]
  oracle=[min(sum(value(other[l])>=value(row[l]) for other in sr) for l in range(2)) for row in sr]
  assert rank(sr,[1,1],SCOPE)==(oracle,[sum(x<=v for x in oracle) for v in oracle]);scalar_checks+=1
 # Exact finite orbit uniform anchor, draws with replacement; no astrophysical data.
 orbit=[(choices[1],choices[2]),(choices[2],choices[3]),(choices[0],choices[1])]
 c=[0,0,0];draws=0
 for a,b,e in itertools.product(range(3),repeat=3):
  _,r=rank([orbit[a],orbit[(a+b)%3],orbit[(a+e)%3]],[2,2],SCOPE);c[r[0]-1]+=1;draws+=1
 assert draws==27 and all(sum(c[:k])*3<=k*draws for k in range(1,4))
 errors=[]
 cases=[('scope',orbit,[2,2],'ACTUAL_HUNTER_RECEIPT'),('missing',[orbit[0],orbit[1][:1]],[2,2],SCOPE),('unresolved',[(('UNRESOLVED',()),choices[0]),orbit[0]],[2,2],SCOPE),('nonfinite',[(finite((float('nan'),0)),choices[0]),orbit[0]],[2,2],SCOPE),('dimension',[(finite((1,)),choices[0]),orbit[0]],[2,2],SCOPE),('empty_finite',[(finite(),choices[0]),orbit[0]],[2,2],SCOPE)]
 for name,rows,dims,scope in cases:
  try:rank(rows,dims,scope)
  except ValueError as e:errors.append(str(e))
  else:raise AssertionError(name)
 assert len(frontier(((0.0,1.0),(-0.0,1.0))))==2
 assert tested==4095 and perm_checks==24570 and prune_checks==scalar_checks==4095 and rejected==1 and len(errors)==6
 return {'digest':digest.hexdigest(),'finite_matrices':tested,'row_permutations':perm_checks,'dominated_route_checks':prune_checks,'scalar_special_case_checks':scalar_checks,'all_absent_rejected':rejected,'signed_zero_ties_preserved':True,'uniform_anchor_draws':draws,'uniform_anchor_rank_counts':c,'errors':errors,'FAP':None}
if __name__=='__main__':print(json.dumps(run(),sort_keys=True,separators=(',',':')))
