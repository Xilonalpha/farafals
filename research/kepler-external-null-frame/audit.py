"""Public-only cross-mission census; no identities emitted or frozen cohort."""
from pathlib import Path
import ast,collections as C,csv,gzip,hashlib,io,json,re,sys
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
here=Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(here/'PLAN.json').read_bytes();plan=json.loads(raw)
alias=here.parent/'exofop-crossmission-identity';p=here.parent/'public-precision-frame';d=p/'raw'
assert H((alias/'keplerticxmatch_20210831.csv.gz').read_bytes())==plan['kic_crossmatch_sha256']
assert H((alias/'KOI_ROWS.csv').read_bytes())==plan['koi_rows_sha256']
assert H((p/'NATIVE_FRAME_ACQUISITION.json').read_bytes())==plan['native_receipts_sha256']
assert H((p/'ACQUISITION.json').read_bytes())==plan['targetlist_receipts_sha256']
# Reuse original vetted parsers and exact matching helper, no private paths.
ss=(p/'analyse.py').read_bytes();assert H(ss)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315'
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4
collections=C;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_functions','exec'))
ss=(p/'cross_half.py').read_bytes();assert H(ss)=='bc379d0f2f6c2a75a272b6405caff5563134847d74459d2d4fa23142b0b638a8'
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name=='match'];assert len(funcs)==1
exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_matching','exec'))
with (alias/'KOI_ROWS.csv').open() as f:
 rows=list(csv.DictReader(f));assert len(rows)==9564 and len({x['kepoi_name'] for x in rows})==9564
 koi={integer(r['kepid']) for r in rows}
with gzip.open(alias/'keplerticxmatch_20210831.csv.gz','rt') as f:
 rows=list(csv.DictReader(f));assert len(rows)==199989 and len({integer(r['kic']) for r in rows})==199989
freq=C.Counter(integer(r['tid']) for r in rows if r['tid'])
single={integer(r['tid']):r for r in rows if r['tid'] and freq[integer(r['tid'])]==1}
direct={t:r for t,r in single.items() if r['notes']=='KepID to TIC in catalog'}
provisional={t for t,r in direct.items() if not r['koi'].strip() and not r['kepler'].strip() and integer(r['kic']) not in koi}
known={t for t,r in direct.items() if not (not r['koi'].strip() and not r['kepler'].strip() and integer(r['kic']) not in koi)}
assert len(provisional)+len(known)==len(direct)
a=json.loads((p/'NATIVE_FRAME_ACQUISITION.json').read_text());assert a['requested']==a['verified']==100 and a['deferred']==0
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
native=C.defaultdict(dict);amb=C.defaultdict(set);n=0
for x in a['all_receipts']:
 b=(p/'native-index-raw'/x['name']).read_bytes()
 assert H(b)==x['sha256'] and len(b)==x['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==x['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups());n+=1
  if t not in provisional:continue
  if t in native[s] and native[s][t]!=line:amb[s].add(t)
  native[s][t]=line
assert n==1644081
geo=C.defaultdict(list);counts=[]
for s in range(1,101):
 b,r=safe_file('targetlist',s);assert b is not None
 ds,_,invalid=tl_parse(b,s);assert not invalid
 exact=0
 for t in native[s].keys() & ds.keys():
  if t in amb[s] or len(ds[t])!=1 or None in ds[t]:continue
  geo[t].append(next(iter(ds[t])));exact+=1
 counts.append(dict(sector=s,provisional_indexed=len(native[s]),unique_planned_geometry=exact))
def capacity(first,second):
 edge=C.defaultdict(list);hosts=0;triples=0
 for t,g in geo.items():
  A=[v for v in g if v[0] in first];B=[v for v in g if v[0] in second]
  if not (A and B):continue
  hosts+=1
  for a in A:
   for b in B:edge[a,b].append(t);triples+=1
 if not edge:return dict(hosts=0,triples=0)
 adj=C.defaultdict(list)
 for a,b in sorted(edge):adj[a].append(b)
 geom,cover=match(adj);A=sorted(adj);B=sorted({b for a,b in edge});ia={a:i for i,a in enumerate(A)};ib={b:i for i,b in enumerate(B)}
 i,j=zip(*((ia[a],ib[b]) for a,b in edge));G=csr_matrix((np.ones(len(i),dtype=np.int8),(i,j)),shape=(len(A),len(B)))
 other=maximum_bipartite_matching(G,perm_type='column');assert int(np.sum(other!=-1))==len(geom)==cover
 chosen={(a,b):edge[a,b] for a,b in geom.items()};w,wc=match(chosen);assert len(set(w.values()))==len(w)
 witness=len(w)
 if witness<len(geom):
  # Search for a constructive exact packing reaching the proven graph upper.
  # Only an explicitly verified feasible witness is used; solver optimality
  # alone is never taken as a certificate.
  from scipy.optimize import milp,Bounds,LinearConstraint
  arr=[(a,b,t) for (a,b),ts in sorted(edge.items()) for t in sorted(ts)]
  T=sorted({t for a,b,t in arr});it={t:i+len(A)+len(B) for i,t in enumerate(T)}
  ri=[];ci=[]
  for k,(a,b,t) in enumerate(arr):
   ri.extend((ia[a],len(A)+ib[b],it[t]));ci.extend((k,k,k))
  Q=csr_matrix((np.ones(len(ri)),(ri,ci)),shape=(len(A)+len(B)+len(T),len(arr)))
  res=milp(-np.ones(len(arr)),integrality=np.ones(len(arr)),bounds=Bounds(0,1),constraints=LinearConstraint(Q,0,1),options={'time_limit':30})
  if res.x is not None:
   chosen=[arr[i] for i,v in enumerate(res.x) if v>.5]
   assert len({a for a,b,t in chosen})==len({b for a,b,t in chosen})==len({t for a,b,t in chosen})==len(chosen)
   assert all(t in edge[a,b] for a,b,t in chosen) and len(chosen)<=len(geom)
   witness=max(witness,len(chosen))
 return dict(hosts=hosts,triples=triples,detector_edges=len(edge),early_detector_nodes=len(A),late_detector_nodes=len(B),detector_pair_upper=len(geom),distinct_host_witness_count=witness,exact_distinct_host_geometry=witness==len(geom))
paper={14,15,16,26}
early=set(range(1,55));late=set(range(55,101))
out=dict(scope=plan['scope'],plan_sha256=H(raw),crossmatch_rows=len(rows),reciprocal_single_ids=len(single),catalog_direct_method=len(direct),distinct_KOI_hosts=len(koi),direct_known_or_ambiguous_label_hosts=len(known),provisional_no_KOI_hosts=len(provisional),native_index_records=n,provisional_with_any_native_planned_geometry=len(geo),provisional_with_two_or_more_native_planned_geometries=sum(len(g)>=2 for g in geo.values()),provisional_on_paper_sector_geometry=sum(any(v[0] in paper for v in g) for g in geo.values()),paper_sector_to_late=capacity(paper,late),all_early_to_late=capacity(early,late),paper_first_three_to_26=capacity({14,15,16},{26}),per_sector=counts,protected_access=False,photometry_downloads=0,full_native_fit_identity_verified=0,kepler_TPS_exact_effective_coverage_verified=0,certified_independent_nulls=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
