"""Research-only mechanics of the already documented synchronized inclusive rank.
Actual Hunter receipts are not accepted as a null orbit. No FAP enabled.
"""
import itertools,math,json,sys,pathlib
if not __debug__: raise RuntimeError('Assertions required')
ABSENT=('VERIFIED_STRUCTURAL_ABSENCE',None)
def finite(x):return ('FINITE',x)
def tuple_score(v):
 if v==ABSENT:return (0,0.)
 if len(v)!=2 or v[0]!='FINITE' or type(v[1]) not in (int,float) or not math.isfinite(v[1]):raise ValueError('UNRESOLVED_OR_INVALID_VALUE')
 return (1,v[1])
def synchronized_rank(rows,scope):
 # This implementation deliberately accepts ONLY exact proof-mechanics cases.
 # A future independently verified invariant group, complete custody and
 # predeclared lane contract are needed for astronomical calibration.
 if scope!='SYNTHETIC_EXACT_ORBIT_MECHANICS':raise ValueError('ASTRONOMICAL_ORBIT_NOT_CERTIFIED')
 if len(rows)<2 or not rows[0] or any(len(r)!=len(rows[0]) for r in rows):raise ValueError('INCOMPLETE_MATRIX')
 x=[list(map(tuple_score,r)) for r in rows];m=len(x);k=len(x[0]);
 if not any(z[0] for r in x for z in r):raise ValueError('NO_FINITE_LANE_SCORE')
 # Signed zero equals measured zero, structural bottom is strictly lower.
 ranks=[[sum(x[j][l]>=x[i][l] for j in range(m)) for l in range(k)] for i in range(m)]
 combined=[min(r) for r in ranks];g=[sum(t<=v for t in combined) for v in combined]
 return dict(laneRanks=ranks,combinedRanks=combined,globalRankNumerators=g,denominator=m,identityRankNumerator=g[0],scope=scope,calibrationEligible=False,FAP=None)
def selftest(actual):
 # Three-point finite invariant group: anchor uniform over orbit, two
 # independent uniform rotations WITH replacement, identity included. Full
 # enumeration (3^3). No simulated photometry or claim of flight invariance.
 orbit=[[finite(4),ABSENT,finite(2)],[finite(0),finite(9),finite(2)],[ABSENT,finite(1),finite(2)]];m=3;counts=[0]*m;checked=0
 for anchor,a,b in itertools.product(range(m),repeat=3):
  rows=[orbit[anchor],orbit[(anchor+a)%m],orbit[(anchor+b)%m]];z=synchronized_rank(rows,'SYNTHETIC_EXACT_ORBIT_MECHANICS');n=z['identityRankNumerator'];counts[n-1]+=1;checked+=1
  # Check permutation equivariance including ties and duplicate draws.
  for order in itertools.permutations(range(m)):
   w=synchronized_rank([rows[i] for i in order],'SYNTHETIC_EXACT_ORBIT_MECHANICS');assert w['globalRankNumerators']==[z['globalRankNumerators'][i] for i in order]
  for cutoff in range(1,m+1):assert sum(v<=cutoff for v in z['globalRankNumerators'])<=cutoff
 assert checked==27 and all(sum(counts[:k])*m<=k*checked for k in range(1,m+1))
 rejected=[]
 for name,rows,scope in [('unknown',[[('UNAVAILABLE',None)],[finite(0)]],'SYNTHETIC_EXACT_ORBIT_MECHANICS'),('missing',[[finite(1)],[finite(1),finite(1)]],'SYNTHETIC_EXACT_ORBIT_MECHANICS'),('all_absent',[[ABSENT],[ABSENT]],'SYNTHETIC_EXACT_ORBIT_MECHANICS'),('real_unverified',[[finite(1)],[finite(2)]],'ACTUAL_HUNTER_RECEIPT')]:
  try:synchronized_rank(rows,scope)
  except ValueError as e:rejected.append([name,str(e)])
  else:raise AssertionError(name)
 # Actual projection must never be treated as exchangeable transforms.
 j=json.loads(pathlib.Path(actual).read_bytes());assert j['rankableFamilyCount']==0 and j['certifiedIndependentNullUnits']==0 and all(t['globalRank'] is None and not t['calibrationEligible'] for t in j['targets']);assert len({t['campaign'] for t in j['targets']})==3
 return dict(scope='EXACT_FINITE_GROUP_MECHANICS_NOT_ASTRONOMICAL_CALIBRATION',uniform_anchor_and_draw_tuples=checked,rank_numerator_counts=counts,denominator=m,permutation_checks=checked*6,invalid_cases_rejected=rejected,actual_targets_rejected_as_null_orbits=len(j['targets']),calibrationEligible=False,FAP=None)
if __name__=='__main__':print(json.dumps(selftest(sys.argv[1]),indent=2,allow_nan=False))
