"""Fresh deterministic public metadata witness with prior reference exclusions fixed before selection."""
import ast,collections,csv,gzip,hashlib,io,json,re,sys
from pathlib import Path
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
sys.setrecursionlimit(5000);p=Path(__file__).parent;rp=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'raw'
raw=(p/'DEVELOPMENT_EXCLUDED_PLAN.json').read_bytes();assert H(raw)=='e3a247952ed461e45ce2b8371a2d240b0123be2af57aa673772e6a89e26d6d21';plan=json.loads(raw)
assert H((p/'PLAN.json').read_bytes())==plan['public_frame_plan_sha256'] and H((p/'CROSS_HALF_PLAN.json').read_bytes())==plan['public_cross_half_plan_sha256'] and H(rp.read_bytes())==plan['reference_sha256']
ss=(p/'analyse.py').read_bytes();assert H(ss)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315';funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4
exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_analysis_functions','exec'))
ss=(p/'cross_half.py').read_bytes();assert H(ss)=='bc379d0f2f6c2a75a272b6405caff5563134847d74459d2d4fa23142b0b638a8'
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name=='match'];assert len(funcs)==1
exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_prior_matching','exec'))
exclude={15363900,231717326,259377017};nsids={'KIC':set(),'EPIC':set()};primary=set();possible=set()
for l in rp.open():
 r=json.loads(l);assert r['partition']=='REFERENCE'
 for a in r['aliases']:
  ns=a['namespace'];v=int(a['identifier'])
  if ns=='TIC':exclude.add(v);(primary if a['relation']=='IDENTITY' else possible).add(v)
  elif ns in nsids:nsids[ns].add(v)
assert len(primary)==10000
for ns,name,sha,col in [('KIC','keplerticxmatch_20210831.csv.gz','9b1848b6d8419fcdb949965be21b63a4aea9c3b86c6bb02dd477084306370733','kic'),('EPIC','k2ticxmatch_20210831.csv.gz','b45566820464f76e2f8a02be9f67088663c57c7661c5591cf41dc9fe1ce59ffc','epic')]:
 f=p.parent/'exofop-crossmission-identity'/name;assert H(f.read_bytes())==sha
 with gzip.open(f,'rt') as s:
  for row in csv.DictReader(s):
   if row['tid'] and int(row[col]) in nsids[ns]:exclude.add(int(row['tid']))
# Frozen known development exclusion set before reading any target list.
exsha=H(json.dumps(sorted(exclude),separators=(',',':')).encode())
early=collections.defaultdict(list);late=collections.defaultdict(list);n=0;excluded_rows=0
for s in range(1,109):
 b,r=safe_file('targetlist',s);assert b is not None
 data,rows,bad=tl_parse(b,s);assert bad==0;n+=rows
 store=early if s<=54 else late
 for t,det in data.items():
  if t in exclude:excluded_rows+=1;continue
  if len(det)==1 and None not in det:store[t].append(next(iter(det)))
common=sorted(set(early)&set(late));edge=collections.defaultdict(list)
for t in common:
 for a in early[t]:
  for b in late[t]:edge[a,b].append(t)
adj=collections.defaultdict(list)
for a,b in sorted(edge):adj[a].append(b)
geom,cover=match(adj);A=sorted(adj);B=sorted({b for a,b in edge});ia={a:i for i,a in enumerate(A)};ib={b:i for i,b in enumerate(B)}
pairs=[(ia[a],ib[b]) for a,b in edge];i,j=zip(*pairs);G=csr_matrix((np.ones(len(i),dtype=np.int8),(i,j)),shape=(len(A),len(B)))
other=maximum_bipartite_matching(G,perm_type='column');assert int(np.sum(other!=-1))==len(geom)
g={(a,b):edge[a,b] for a,b in geom.items()};witness,wcover=match(g)
assert len(set(witness.values()))==len(witness) and not (set(witness.values())&exclude)
nodes=[node for (a,b) in witness for node in (a,b)];assert len(nodes)==len(set(nodes))
wbytes=json.dumps([(a,b,t) for (a,b),t in sorted(witness.items())],separators=(',',':')).encode()
out=p/'PRIVATE_DEVELOPMENT_EXCLUDED_WITNESS.json';out.write_bytes(wbytes);out.chmod(0o600)
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'complete_prior_reference_primary_ids':len(primary),'complete_prior_reference_possible_TIC_aliases':len(possible),'whole_known_development_exclusion_TIC_count':len(exclude),'exclusion_set_sha256':exsha,'public_target_rows':n,'public_rows_excluded_before_matching':excluded_rows,'public_common_TICs_after_exclusion':len(common),'public_detector_pair_edges':len(edge),'max_detector_geometry':len(geom),'min_vertex_cover':cover,'independent_scipy_cardinality':int(np.sum(other!=-1)),'unique_TIC_witness':len(witness),'unique_TIC_witness_min_cover':wcover,'exact_geometry_and_distinct_TIC_maximum_proven':len(witness)==len(geom),'witness_sha256':H(wbytes),'overlap_with_predeclared_exclusions':0,'protected_access':False,'new_photometry':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2,allow_nan=False))
