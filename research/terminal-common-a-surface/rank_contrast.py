import json,collections,math,itertools,hashlib
from pathlib import Path
p=Path(__file__).parent;raw=(p/'RESULT.json').read_bytes();r=json.loads(raw);rows=r['rows'];assert len(rows)==297
g=collections.defaultdict(list);common=collections.defaultdict(list)
for a in rows:
 assert a['A']['status']=='RETURNED'
 common[a['tic'],a['pass'],a['model']].append(a)
 g[a['tic'],a['pass'],a['lane'],a['original_A_score_lane'],a['model']].append(a)
def sign(x):return (x>0)-(x<0)
N=collections.Counter();details=[]
for k,v in sorted(g.items()):
 if len(v)<2:continue
 rawmax=max(x['original_A_raw_score'] for x in v);physmax=max(x['A']['signed_z'] for x in v)
 rs={x['ordinal'] for x in v if x['original_A_raw_score']==rawmax};ps={x['ordinal'] for x in v if x['A']['signed_z']==physmax}
 c=collections.Counter()
 for a,b in itertools.combinations(v,2):
  x=sign(a['original_A_raw_score']-b['original_A_raw_score']);y=sign(a['A']['signed_z']-b['A']['signed_z'])
  c['pairs']+=1
  c['strict_inversions']+=int(x*y<0)
  c['one_tie']+=int((x==0)!=(y==0))
 N.update(c);N['multi_route_groups']+=1;N['disjoint_maxima_groups']+=int(not(rs&ps))
 details.append({'group':k,'routes':len(v),'raw_max_ordinals':sorted(rs),'physical_A_max_ordinals':sorted(ps),'counts':dict(c)})
winners=[]
for k,v in sorted(common.items()):
 m=max(x['A']['signed_z'] for x in v);w=[x for x in v if x['A']['signed_z']==m]
 winners.append({'group':k,'A_max_signed_z':m,'winners':[{'ordinal':x['ordinal'],'lane':x['lane'],'B_status':x['B_status'],'B_primary_signed_z':x['B_primary_signed_z'],'actual_repeat_and_morphology_pass':x['actual_repeat_and_morphology_pass']} for x in w]})
print(json.dumps({'scope':'A_ONLY_RANK_CONTRAST_DESCRIPTIVE_NO_NEW_SELECTION_RULE','input_sha256':hashlib.sha256(raw).hexdigest(),'within_original_score_lane':dict(N),'within_lane_groups':details,'common_A_only_maxima':winners,'FAP':None,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
