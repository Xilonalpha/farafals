"""Whole public pinned native resource indexes; no private or protected inputs."""
import ast,csv,collections,gzip,hashlib,io,json,re,sys
from pathlib import Path
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
sys.setrecursionlimit(5000);S109=Path(__file__).resolve().parent;Q=S109.parent/'public-native-late-extension';p=Q.parent/'public-precision-frame';H=lambda b:hashlib.sha256(b).hexdigest();d=p/'raw'
raw=(p/'NATIVE_FRAME_PLAN.json').read_bytes();plan=json.loads(raw);a=json.loads((p/'NATIVE_FRAME_ACQUISITION.json').read_bytes());assert a['requested']==a['verified']==100 and a['deferred']==0
ss=(p/'analyse.py').read_bytes();assert H(ss)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315';funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_functions','exec'))
ss=(p/'cross_half.py').read_bytes();assert H(ss)=='bc379d0f2f6c2a75a272b6405caff5563134847d74459d2d4fa23142b0b638a8';funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name=='match'];assert len(funcs)==1;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_matching','exec'))
# Strict complete native index, exact gzip CRC and native file-name identity.
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');data=collections.defaultdict(dict);ambiguous=collections.defaultdict(set);n=0;duplicates=0
for x in a['all_receipts']:
 b=(p/'native-index-raw'/x['name']).read_bytes();assert H(b)==x['sha256'] and len(b)==x['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==x['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups());assert s>0 and t>0;n+=1
  if t in data[s]:
   if data[s][t]==line:duplicates+=1
   else:ambiguous[s].add(t)
  else:data[s][t]=line
original_native_unique=sum(map(len,data.values()));assert original_native_unique==1644081 and len(data)==100
extension=json.loads((Q/'ACQUISITION.json').read_text());raw2=(Q/'PLAN.json').read_bytes();assert H(raw2)==extension['plan_sha256']
newsectors=[];newrows=0
for x in extension['receipts']:
 if x['outcome']!='PUBLIC_INDEX_BYTES_RETAINED':continue
 sec=x['sector'];assert sec in (105,106,107,108) and sec not in data and sec not in newsectors
 b=(Q/f'S{sec}.sh.txt').read_bytes();assert H(b)==x['sha256'] and len(b)==x['bytes'] and x['http']==200
 ls=b.decode('ascii').splitlines();assert ls[0]=='#!/bin/sh' and len(ls)>1
 for line in ls[1:]:
  m=re.fullmatch(r'curl -C - -L -o (tess\d{13}-s\d{4}-\d{16}-\d{4}-s_lc\.fits) https://mast\.stsci\.edu/api/v0\.1/Download/file/\?uri=mast:TESS/product/\1',line)
  assert m,'unexpected public script text'
  name=m[1];m2=pat.fullmatch(name);s,t=map(int,m2.groups());assert s==sec and t>0;n+=1;newrows+=1
  if t in data[s]:
   if data[s][t]==name:duplicates+=1
   else:ambiguous[s].add(t)
  else:data[s][t]=name
 newsectors.append(sec)
assert newsectors,'nothing newly verified; no repeated baseline execution justified'
# Latest official native sector109, independently verified source hashes and exact LC-TP pairing in sector audit.
new=json.loads((S109/'SECTOR_RESULT.json').read_bytes());assert new['same_revision_native_LC_TP']==11062
b=(S109/'LC.txt').read_bytes();assert H(b)==new['input_hashes']['LC']
assert 109 not in data
for line in b.decode('ascii').splitlines()[1:]:
 m=re.fullmatch(r'curl -C - -L -o (tess\d{13}-s0109-(\d{16})-\d{4}-s_lc\.fits) https://mast\.stsci\.edu/api/v0\.1/Download/file/\?uri=mast:TESS/product/\1',line)
 assert m;t=int(m[2]);assert t not in data[109];data[109][t]=m[1];n+=1
assert len(data[109])==11062

native_unique=sum(map(len,data.values()));amb=sum(map(len,ambiguous.values()));assert n>=native_unique
# A missing target list / product never denotes lack of an actual transit.
planned=0;joined=0;joined_amb=0;planned_not_native=0;native_not_planned=0;invalid=0;early=collections.defaultdict(list);late=collections.defaultdict(list);sector_counts=[]
for s in sorted(set(range(1,109))|set(data)):
 b,r=safe_file('targetlist',s) if s!=109 else ((S109/'planned.txt').read_bytes(),None);
 if s==109:assert H(b)==new['input_hashes']['planned']
 native=set(data.get(s,{}));record={'sector':s,'native_unique_TICs':len(native),'ambiguous_native_revision_TICs':len(ambiguous[s]),'planned_available':b is not None}
 if b is None:sector_counts.append(record);continue
 ds,rows,bad=tl_parse(b,s);assert bad==0;planned+=rows;inter=native&ds.keys();planned_not_native+=len(ds.keys()-native);native_not_planned+=len(native-ds.keys());joined+=len(inter);joined_amb+=len(inter&ambiguous[s]);selected=0;unresolved=0
 for t in inter:
  if t in ambiguous[s] or len(ds[t])!=1 or None in ds[t]:unresolved+=1;continue
  (early if s<=54 else late)[t].append(next(iter(ds[t])));selected+=1
 record.update(planned_rows=rows,joined_native_planned=len(inter),native_without_planned=len(native-ds.keys()),planned_without_native_index=len(ds.keys()-native),unique_usable_geometry=selected,unresolved_join=unresolved);sector_counts.append(record)
common=sorted(set(early)&set(late));edge=collections.defaultdict(list)
for t in common:
 for a0 in early[t]:
  for b0 in late[t]:edge[a0,b0].append(t)
adj=collections.defaultdict(list)
for a0,b0 in sorted(edge):adj[a0].append(b0)
geom,cover=match(adj);A=sorted(adj);B=sorted({b0 for a0,b0 in edge});ia={a0:i for i,a0 in enumerate(A)};ib={b0:i for i,b0 in enumerate(B)};ii,jj=zip(*((ia[a0],ib[b0]) for a0,b0 in edge));G=csr_matrix((np.ones(len(ii),dtype=np.int8),(ii,jj)),shape=(len(A),len(B)));other=maximum_bipartite_matching(G,perm_type='column');assert int(np.sum(other!=-1))==len(geom)
g={(a0,b0):edge[a0,b0] for a0,b0 in geom.items()};candidate,wcover=match(g);assert len(set(candidate.values()))==len(candidate) and all(t in g[ab] for ab,t in candidate.items());nodes=[node for ab in candidate for node in ab];assert len(nodes)==len(set(nodes))
print(json.dumps({'scope':'NEW_PUBLIC_NATIVE_S109_GEOMETRY_EXTENSION','plan_sha256':H((S109/'PLAN.json').read_bytes()),'previous_extension_plan_sha256':H(raw2),'baseline_plan_sha256':H(raw),'new_verified_sectors':newsectors+[109],'new_native_records':newrows+len(data[109]),'since_previous_S105_S108_extension':len(data[109]),'previous_S105_S108_capacity':753,'prior_native_unique_target_sector_rows':original_native_unique,'prior_max_detector_geometry':701,'native_index_shards_verified':100,'native_records':n,'native_unique_target_sector_rows':native_unique,'native_exact_duplicate_rows':duplicates,'native_ambiguous_revision_TIC_sector_rows':amb,'native_sector_count':len(data),'native_sector_min':min(data),'native_sector_max':max(data),'public_planned_rows':planned,'native_planned_join_count':joined,'join_ambiguous_native_revision':joined_amb,'planned_rows_absent_from_native_snapshot':planned_not_native,'native_rows_without_planned_metadata':native_not_planned,'native_planned_early_late_common_TICs':len(common),'distinct_detector_pair_edges':len(edge),'max_detector_geometry':len(geom),'min_vertex_cover':cover,'independent_scipy_cardinality':int(np.sum(other!=-1)),'distinct_TIC_feasibility_count':len(candidate),'distinct_TIC_min_cover':wcover,'exact_geometry_and_distinct_TIC_maximum_proven':len(candidate)==len(geom),'sector_aggregates':sector_counts,'protected_roster_access':False,'photometry_downloads':0,'actual_native_product_bytes_verified':False,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
