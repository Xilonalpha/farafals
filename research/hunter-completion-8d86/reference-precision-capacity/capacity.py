"""Exact detector geometry matching for a fixed contextual CDPP design. No target identities output."""
import collections,csv,hashlib,io,json,math,sys,zipfile
from pathlib import Path
from fractions import Fraction as F
from decimal import Decimal
import numpy as np
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import maximum_bipartite_matching
p=Path(__file__).parent;source=Path(sys.argv[1]);geometry=Path(sys.argv[2]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'PLAN.json').read_bytes();assert H(raw)=='5b7d8f3b2a3e3c3245df1e2e94e9a7788c44534e423879787ae3381a9685cdaf';plan=json.loads(raw)
assert H(source.read_bytes())==plan['source CDPP_archive_sha256'] and H(geometry.read_bytes())==plan['source_geometry_sha256']
with zipfile.ZipFile(source) as z:
 b=z.read('delivery/REFERENCE-PRODUCT-CDPP.tsv');assert H(b)==plan['source_CDPP_table_sha256'];cdpp={(int(r['tic']),r['side']):r for r in csv.DictReader(io.StringIO(b.decode()),delimiter='\t')}
assert len(cdpp)==20000 and all(r['side'] in ('A','B') and r['source_status']=='VERIFIED_SOURCE' and r['match_status']=='TIC_SECTOR_MATCH' for r in cdpp.values())
pairs=collections.defaultdict(dict);seen=set()
for line in geometry.open():
 x=json.loads(line,parse_float=Decimal)['acquisition'];t=int(x['tic']);side=x['side'];key=t,side;assert key not in seen;seen.add(key)
 row=cdpp[key]
 if x['status']!='TRANSFERRED_VERIFIED':continue
 k=tuple(int(x[f]) for f in ('sector','camera','ccd'))
 assert row['hunter_file']==x['filename'] and row['hunter_sha256']==x['sha256'] and int(row['sector'])==k[0] and int(row['hunter_camera'])==k[1] and int(row['hunter_ccd'])==k[2]
 span=F(x['last_BTJD'])-F(x['first_BTJD']);assert span>0
 vals={d:F(row['rrmscdpp'+f'{d:04.1f}'.replace('.','p')]) for d in plan['design_duration_hours']};assert all(v>0 for v in vals.values())
 pairs[t][side]=(k,span,vals)
assert len(seen)==20000 and len(pairs)==9994
# Ignore target identity from here: each native pair is simply one candidate graph edge with metadata.
items=[(v['A'],v['B']) for v in pairs.values() if set(v)=={'A','B'}];assert len(items)==9979
nodesA=sorted({x[0][0] for x in items});nodesB=sorted({x[1][0] for x in items});assert not set(nodesA)&set(nodesB)
def verify_matching(edges):
 if not edges:return (0,0)
 adj=collections.defaultdict(list)
 for a,b in sorted(edges):adj[a].append(b)
 # independent deterministic augmenting path maximum matching
 matchB={}
 def visit(a,seen):
  for b in adj[a]:
   if b in seen:continue
   seen.add(b)
   if b not in matchB or visit(matchB[b],seen):matchB[b]=a;return True
  return False
 for a in sorted(adj):visit(a,set())
 matchA={a:b for b,a in matchB.items()};assert len(matchA)==len(matchB)
 # Alternating path reachable set from unmatched A; Konig vertex cover certificate.
 ZA=set(adj)-set(matchA);ZB=set();q=list(ZA)
 for a in q:
  for b in adj[a]:
   if matchA.get(a)==b or b in ZB:continue
   ZB.add(b)
   if b in matchB and matchB[b] not in ZA:ZA.add(matchB[b]);q.append(matchB[b])
 coverA=set(adj)-ZA;coverB=ZB
 assert all(a in coverA or b in coverB for a,b in edges)
 assert len(coverA)+len(coverB)==len(matchB)
 ia={a:i for i,a in enumerate(nodesA)};ib={b:i for i,b in enumerate(nodesB)}
 coords=[(ia[a],ib[b]) for a,b in edges];i,j=zip(*coords);G=csr_matrix((np.ones(len(i),dtype=np.int8),(i,j)),shape=(len(nodesA),len(nodesB)))
 s=maximum_bipartite_matching(G,perm_type='column');num=int(np.sum(s!=-1));assert num==len(matchB)
 return num,len(edges)
base,base_edges=verify_matching({(a[0],b[0]) for a,b in items})
results=[]
for period0 in plan['design_period_days']:
 period=F(str(period0))
 for duration in plan['design_duration_hours']:
  required=[]
  for a,b in items:
   nA=math.floor(a[1]/period)+1;nB=math.floor(b[1]/period)+1
   threshold=max((F(71,10)*a[2][duration])**2/nA,(F(71,10)*b[2][duration])**2/nB)
   required.append((threshold,a[0],b[0]))
  for depth in plan['design_depths_ppm']:
   qualified=[(a,b) for t,a,b in required if t<=depth*depth]
   cap,nedges=verify_matching(set(qualified))
   results.append({'period_days':period0,'duration_hours':duration,'depth_ppm':depth,'geometry_scope':'BELOW_STANDARD_PERIOD_EXPLORATORY_ONLY' if period<F(3,5) else 'CONTEXTUAL_STANDARD_PERIOD_RANGE_ONLY','proxy_eligible_pairs':len(qualified),'eligible_detector_edges':nedges,'exact_max_detector_disjoint_pairs':cap})
out={'scope':plan['scope'],'plan_sha256':H(raw),'reference_products':len(seen),'admitted_complete_native_pairs':len(items),'A_nodes':len(nodesA),'B_nodes':len(nodesB),'all_native_pair_edges':base_edges,'unrestricted_exact_max_detector_disjoint_pairs':base,'configurations':len(results),'matching_cardinality_and_cover_checks':len(results)+1,'design_rows':results,'certified_independent_nulls':0,'protected_access':False,'new_photometry':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
