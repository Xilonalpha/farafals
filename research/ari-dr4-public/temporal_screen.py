"""Public membership only, previously frozen 3152; alternative temporal metadata geometry."""
import ast,collections,csv,gzip,hashlib,io,json,re,sys,pathlib
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
P=pathlib.Path(__file__).parent;p=P.parent/'public-precision-frame';d=p/'raw';H=lambda b:hashlib.sha256(b).hexdigest();sys.setrecursionlimit(5000)
b=(P/'PUBLIC_SCREENING_FRAME_3152.local.json').read_bytes();assert H(b)=='e255bcd09d17be83f774fcece880979ee65567504a335bfa41e78f653d48bde8'
frame=json.loads(b);ids={r['tic']for r in frame};assert len(ids)==3152
ss=(p/'analyse.py').read_bytes();assert H(ss)=='b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315'
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_functions','exec'))
ss=(p/'cross_half.py').read_bytes();assert H(ss)=='bc379d0f2f6c2a75a272b6405caff5563134847d74459d2d4fa23142b0b638a8'
funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef) and x.name=='match'];assert len(funcs)==1;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_matching','exec'))
a=json.loads((p/'NATIVE_FRAME_ACQUISITION.json').read_bytes());assert a['requested']==a['verified']==100 and a['deferred']==0
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');native=collections.defaultdict(dict);amb=collections.defaultdict(set);n=0
for r in a['all_receipts']:
 b=(p/'native-index-raw'/r['name']).read_bytes();assert H(b)==r['sha256'] and len(b)==r['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==r['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups());n+=1
  if t not in ids:continue
  if t in native[s] and native[s][t]!=line:amb[s].add(t)
  else:native[s][t]=line
assert n==1644081
planned=collections.defaultdict(list);actual=collections.defaultdict(list);sectors={};source=[]
for s in range(1,109):
 b,r=safe_file('targetlist',s);assert b is not None
 data,rows,bad=tl_parse(b,s);assert bad==0;source.append({'sector':s,'sha256':r['sha256'],'rows':rows})
 q=ids&data.keys();assert all(len(data[t])==1 and None not in data[t]for t in q)
 valid=(q&native[s].keys())-amb[s]
 for t in q:planned[t].append(next(iter(data[t])))
 for t in valid:actual[t].append(next(iter(data[t])))
 sectors[s]={'planned_screen_rows':len(q),'native_index_screen_rows':len(valid)}
assert set(planned)==ids and all({99,100}<={s for s,c,d in v}for v in planned.values())
# Check nominal source membership and all detector assignments independently from raw CSV.
for s in range(1,109):
 b,_=safe_file('targetlist',s);rows=csv.DictReader(lines(b));other={(int(r['TICID']),s,int(r['Camera']),int(r['CCD'])) for r in rows if int(r['TICID']) in ids};assert other=={(t,*node)for t,vs in planned.items()for node in vs if node[0]==s}
def capacity(mapping,mode,exclude_same):
 edge=collections.defaultdict(set)
 for tic,vs in mapping.items():
  A=[v for v in vs if v[0]<=54];B=[v for v in vs if v[0]>=55 and (not exclude_same or v[0] not in(99,100))]
  for a in A:
   for b in B:
    a0=a if mode=='detector' else (a[0],);b0=b if mode=='detector' else (b[0],)
    edge[a0,b0].add(tic)
 if not edge:return {'matched':0}
 adj=collections.defaultdict(list)
 for a,b in sorted(edge):adj[a].append(b)
 geom,cover=match(adj);A=sorted(adj);B=sorted({b for a,b in edge});ia={a:i for i,a in enumerate(A)};ib={b:i for i,b in enumerate(B)};ii,jj=zip(*((ia[a],ib[b])for a,b in edge));matrix=csr_matrix((np.ones(len(ii),dtype=np.int8),(ii,jj)),shape=(len(A),len(B)))
 other=maximum_bipartite_matching(matrix,perm_type='column');assert int(np.sum(other!=-1))==len(geom)==cover
 chosen={(a,b):sorted(edge[a,b])for a,b in geom.items()};wit,wcover=match(chosen);assert len(set(wit.values()))==len(wit) and all(t in edge[ab]for ab,t in wit.items());nodes=[v for ab in wit for v in ab];assert len(nodes)==len(set(nodes))
 return {'all_candidate_TICs':len(set.union(*edge.values())),'distinct_edges':len(edge),'TIC_edge_instances':sum(map(len,edge.values())),'early_nodes':len(A),'late_nodes':len(B),'exact_geometry_upper':len(geom),'min_vertex_cover':cover,'independent_scipy':int(np.sum(other!=-1)),'distinct_TIC_witness':len(wit),'distinct_TIC_min_cover_for_chosen_edges':wcover,'exact_geometry_distinct_TIC_max_attained':len(wit)==len(geom),'witness_sha256':H(json.dumps([(a,b,t)for(a,b),t in sorted(wit.items())],separators=(',',':')).encode())}
out={'scope':'3152_FROZEN_PUBLIC_SCREEN_ALTERNATIVE_TEMPORAL_GEOMETRY_ONLY','n_screen':len(ids),'native_index_shards_verified':100,'native_records_checked':n,'public_targetlists_verified':108,'source_receipts':source,'sectors':sectors,'designs':{},'visits':{},'protected_roster_access':False,'new_photometry':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
for name,m in [('planned',planned),('native',actual)]:
 c=collections.Counter(len(v)for v in m.values());c[0]=len(ids-set(m))
 out['visits'][name]={'screen_members_with_visit':len(m),'total_visits':sum(map(len,m.values())),'visit_count_histogram':dict(sorted(c.items())),'with_at_least_one_other_sector':sum(any(v[0]not in(99,100)for v in vs)for vs in m.values()),'with_early_visit':sum(any(v[0]<=54 for v in vs)for vs in m.values()),'with_late_non99_100_visit':sum(any(v[0]>=55 and v[0]not in(99,100)for v in vs)for vs in m.values()),'distinct_sectors':len({v[0]for vs in m.values()for v in vs})}
 for mode in ('detector','sector'):
  for excl in (False,True):out['designs'][f'{name}_{mode}_'+('exclude_B99_100'if excl else 'all_crosshalf')]=capacity(m,mode,excl)
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
