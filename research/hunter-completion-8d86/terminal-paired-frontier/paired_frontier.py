"""Numerical same-route frontier only, not a Hunter decision or calibrated statistic."""
from pathlib import Path
import collections,hashlib,itertools,json,math,struct,sys
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'terminal-paired-frontier'
assert H((d/'PLAN.json').read_bytes())=='4ec929ab8cedc20e8d8528e3f55d03775d5ccaf1e9f10d7747d14820beb2d759'
src=p/'OBSERVED_TERMINAL_VECTOR.json';assert H(src.read_bytes())=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'
data=json.loads(src.read_bytes());assert len(data['rows'])==140 and data['certified_independent_nulls']==0 and data['rankable_complete_family_maximum'] is None
def strict_dom(x,y):
 assert len(x)==len(y)
 return all(a>=b for a,b in zip(x,y)) and any(a>b for a,b in zip(x,y))
def frontier(vectors):
 # Ties are retained, not collapsed. Each dropped record must have a maximal
 # recorded witness; this directly proves equality of all increasing scalars' maxima.
 n=len(vectors);f=[i for i in range(n) if not any(strict_dom(vectors[j],vectors[i]) for j in range(n))]
 w={}
 for i in range(n):
  if i not in f:
   witnesses=[j for j in f if strict_dom(vectors[j],vectors[i])]
   assert witnesses;w[i]=min(witnesses)
 return f,w
def small_mechanics():
 cases=checks=0
 for vals in itertools.product(range(2),repeat=6):
  v=[vals[0:2],vals[2:4],vals[4:6]];f,w=frontier(v);cases+=1
  for threshold in itertools.product(range(2),repeat=2):
   def exists(rows):return any(all(a>=b for a,b in zip(x,threshold)) for x in rows)
   assert exists(v)==exists([v[i] for i in f]);checks+=1
  # all equal score copies must survive
  if len(set(v))==1:assert len(f)==3
 # Two routes carry different strong stages; artificial componentwise upper
 # envelope crosses both thresholds, though no actual route does.
 v=[(10,1),(1,10)];f,w=frontier(v);assert f==[0,1] and not w
 synthetic=tuple(max(x[i] for x in v) for i in range(2))
 assert synthetic==(10,10) and synthetic not in v
 return {'exact_small_matrices':cases,'threshold_feasibility_checks':checks,'cross_route_stitching_counterexample':{'actual_vectors':v,'unattained_componentwise_maximum':synthetic}}
groups=collections.defaultdict(list);unresolved=[];all_keys=set()
for idx,r in enumerate(data['rows']):
 assert r['calibration_eligible'] is False
 a=r['A_raw_score'];assert type(a) in (float,int) and math.isfinite(a)
 if 'A_raw_score_bits' in r:
  assert int(r['A_raw_score_bits'])==struct.unpack('>Q',struct.pack('>d',a))[0];assert r['A_score_status']=='FINITE_UNCENSORED_SCORE'
 assert len(r['clock_binary64'])==3 and len(r['B_models'])==3 and [m['model'] for m in r['B_models']]==[0,1,2]
 for m in r['B_models']:
  key=(r['tic'],r['B_fits_sha256'],r['A_score_lane'],r['lane'],r['pass'],r['B_score_scope'],m['model'])
  all_keys.add(key);ref={'input_route_ordinal':idx,'model':m['model'],'review_sha256':r['review_sha256'],'clock_binary64':r['clock_binary64'],'A_score':a}
  if m['status']=='CONDITIONAL_JOINT_FIT_RETURNED':
   assert len(m['signed_z'])==5 and len(m['primary_minus_control_z'])==4 and all(k>0 for k in m['template_rows'])
   v=(a,m['signed_z'][0],*m['primary_minus_control_z']);assert len(v)==6 and all(type(q) in (int,float) and math.isfinite(q) for q in v)
   groups[key].append((ref,v))
  else:
   assert m['status']=='NO_ESTIMABLE_JOINT_FIT' and m['signed_z'] is None and m['primary_minus_control_z'] is None
   unresolved.append({'family':key,'route':ref,'reason':m['status'],'template_rows':m['template_rows'],'treatment':'UNRESOLVED_NOT_PRUNED_NOT_ZERO'})
out=[]
for k in sorted(all_keys):
 rows=groups[k];vec=[x[1] for x in rows];un=[x for x in unresolved if x['family']==k]
 if not vec:
  out.append({'family':k,'finite_count':0,'unresolved_count':len(un),'status':'NO_FINITE_POINTS_UNRESOLVED','numerical_frontier':[],'strict_dominance_witnesses':[],'componentwise_maximum':None,'maximum_jointly_attained':None})
  continue
 f,w=frontier(vec);upper=tuple(max(v[c] for v in vec) for c in range(6))
 assert tuple(max(vec[i][c] for i in f) for c in range(6))==upper
 exact_joint=[i for i,v in enumerate(vec) if v==upper]
 maxima=[{'coordinate':c,'route_ordinals':[rows[i][0]['input_route_ordinal'] for i,v in enumerate(vec) if v[c]==upper[c]]} for c in range(6)]
 witnesses=[{'strictly_dominated_input_route_ordinal':rows[i][0]['input_route_ordinal'],'maximal_witness_input_route_ordinal':rows[j][0]['input_route_ordinal'],'dominated_vector':vec[i],'witness_vector':vec[j]} for i,j in sorted(w.items())]
 assert all(strict_dom(x['witness_vector'],x['dominated_vector']) for x in witnesses)
 out.append({'family':k,'finite_count':len(vec),'unresolved_count':len(un),'status':'OBSERVED_NUMERIC_FRONTIER_ONLY','numerical_frontier':[rows[i][0]|{'vector':vec[i]} for i in f],'strict_dominance_witnesses':witnesses,'componentwise_maximum':upper,'maximum_jointly_attained':bool(exact_joint),'joint_maximum_route_ordinals':[rows[i][0]['input_route_ordinal'] for i in exact_joint],'component_maximizers':maxima,'A_and_primary_B_jointly_attained':any(v[0]==upper[0] and v[1]==upper[1] for v in vec)})
finite=sum(x['finite_count'] for x in out);nfront=sum(len(x['numerical_frontier']) for x in out);ndom=sum(len(x['strict_dominance_witnesses']) for x in out)
assert finite==405 and len(unresolved)==15 and nfront+ndom==finite
counts={'families':len(out),'finite_families':sum(x['finite_count']>0 for x in out),'finite_multi_route_families':sum(x['finite_count']>1 for x in out),'unresolved_families':sum(x['unresolved_count']>0 for x in out),'finite_route_model_instances':finite,'unresolved_route_model_instances':len(unresolved),'observed_frontier_instances':nfront,'strict_numeric_dominance_instances':ndom,'nonattained_componentwise_maximum_families':sum(x['maximum_jointly_attained'] is False for x in out),'nonattained_A_and_primary_B_maximum_families':sum(x.get('A_and_primary_B_jointly_attained') is False for x in out)}
print(json.dumps({'scope':'OBSERVED_NUMERIC_FRONTIER_NOT_COMPLETE_FAMILY_STATISTIC_NOT_NULL_CALIBRATION','input_sha256':H(src.read_bytes()),'plan_sha256':H((d/'PLAN.json').read_bytes()),'coordinates':['A raw score','B primary signed z','B contrast 0','B contrast 1','B contrast 2','B contrast 3'],'counts':counts,'synthetic_mechanics':small_mechanics(),'families':out,'unresolved':unresolved,'all_original_records_retained':True,'new_photometry':False,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True,allow_nan=False))
