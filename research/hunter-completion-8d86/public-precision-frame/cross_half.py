"""Public metadata only. Exact bipartite geometry upper and unique-TIC witness."""
import ast,collections,csv,hashlib,io,json,re,sys
from pathlib import Path
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
sys.setrecursionlimit(5000)
p=Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();d=p/'raw'
raw=(p/'CROSS_HALF_PLAN.json').read_bytes();assert H(raw)=='eebe5d465656358125a55368f32bad5ea6a0b965db86d7fcf37fa89454d05200';plan=json.loads(raw);assert H((p/'PLAN.json').read_bytes())==plan['prior_public_frame_plan_sha256']
ss=(p/'analyse.py').read_bytes();assert H(ss)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315'
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4
exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_analysis_functions','exec'))
early=collections.defaultdict(list);late=collections.defaultdict(list);n=0;bad=0;source=[]
for s in range(1,109):
 b,r=safe_file('targetlist',s);assert b is not None
 data,rows,invalid=tl_parse(b,s);n+=rows;bad+=invalid;source.append({'sector':s,'source_sha256':r['sha256'],'rows':rows})
 out=early if s<=54 else late
 for t,det in data.items():
  if len(det)==1 and None not in det:out[t].append(next(iter(det)))
 common= None
common=sorted(set(early)&set(late));edge=collections.defaultdict(list)
for t in common:
 for a in early[t]:
  for b in late[t]:
   edge[a,b].append(t)
adj=collections.defaultdict(list)
for a,b in sorted(edge):adj[a].append(b)
def match(adj):
 right={}
 def aug(a,seen):
  for b in adj[a]:
   if b in seen:continue
   seen.add(b)
   if b not in right or aug(right[b],seen):right[b]=a;return True
  return False
 for a in sorted(adj):aug(a,set())
 left={a:b for b,a in right.items()};assert len(left)==len(right)
 ZA=set(adj)-set(left);ZB=set();q=list(ZA)
 for a in q:
  for b in adj[a]:
   if left.get(a)==b or b in ZB:continue
   ZB.add(b)
   if b in right and right[b] not in ZA:ZA.add(right[b]);q.append(right[b])
 ca=set(adj)-ZA;cb=ZB;assert len(ca)+len(cb)==len(left) and all(a in ca or b in cb for a in adj for b in adj[a])
 return left,len(ca)+len(cb)
geom,cover=match(adj);A=sorted(adj);B=sorted({b for a,b in edge});ia={a:i for i,a in enumerate(A)};ib={b:i for i,b in enumerate(B)}
pairs=[(ia[a],ib[b]) for a,b in edge];i,j=zip(*pairs);G=csr_matrix((np.ones(len(i),dtype=np.int8),(i,j)),shape=(len(A),len(B)))
other=maximum_bipartite_matching(G,perm_type='column');assert int(np.sum(other!=-1))==len(geom)
# Assign one distinct public TIC to each chosen detector edge; exact second matching.
g={ (a,b):edge[a,b] for a,b in geom.items() };witness,wcover=match(g)
assert len(set(witness.values()))==len(witness)
assert all(t in edge[ab] for ab,t in witness.items())
nodes=[node for (a,b) in witness for node in (a,b)];assert len(nodes)==len(set(nodes))
wbytes=json.dumps([(a,b,t) for (a,b),t in sorted(witness.items())],separators=(',',':')).encode();wsha=H(wbytes)
if '--private-witness' in sys.argv:
 # Local only; never commit or display target membership. The result hash must remain identical.
 out=p/'PRIVATE_WITNESS.json';out.write_bytes(wbytes);out.chmod(0o600)
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'public_target_rows':n,'public_invalid_assignment_rows':bad,'source_receipts':source,'early_unique_TICs':len(early),'late_unique_TICs':len(late),'common_unique_TICs':len(common),'distinct_detector_pair_edges':len(edge),'public_TIC_detector_edge_instances':sum(map(len,edge.values())),'early_detector_nodes':len(A),'late_detector_nodes':len(B),'maximum_detector_matching':len(geom),'minimum_detector_vertex_cover':cover,'independent_scipy_cardinality':int(np.sum(other!=-1)),'unique_TIC_witness_matching_on_selected_edges':len(witness),'unique_TIC_witness_minimum_vertex_cover':wcover,'exact_geometry_and_distinct_TIC_maximum_proven':len(witness)==len(geom),'witness_sha256':wsha,'protected_access':False,'new_photometry':0,'independent_nulls_certified':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2,allow_nan=False))
