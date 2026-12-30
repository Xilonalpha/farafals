"""Compare only separately acquired full public maps, not private or protected lists."""
import collections,hashlib,json
from pathlib import Path
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
files=[(P/'LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json','f5801b12985e94bfd90bdce356d689904b279ac16be9678fab3c40079a244dbc'),(R/'public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json','8d45d30140f710f7b1d992b110e88859c95a7b56ca6c2bca6fe9e9e9d46683b0'),(R/'external-sb2-spectroscopic/public-identity-qualification/PUBLIC_ALL_221_ALIAS_MAP.json','538431c4e7e3f8f2dac7fd791261273167203864c40a5b5a75e8fa90e6458ab0')]
rows=[]
for f,h in files:
 b=f.read_bytes();assert H(b)==h;rows.append({r.get('tic',r.get('requested_tic')):r for r in json.loads(b)})
a=rows[0];weak=set(json.loads((R/'public-paired-astronomical-qualification/LOCAL_FROZEN_WEAK_50PPM.json').read_bytes()));assert len(weak)==25
out={}
for name,other in zip(('public_S99_S100','public_SB2'),rows[1:]):
 common=a.keys()&other.keys();rev=collections.defaultdict(set)
 for t,r in other.items():
  for k in ('dr2','dr3'):
   for v in r[k]:rev[k,v].add(t)
 c=collections.Counter();w=collections.Counter()
 for t,r in a.items():
  for k in ('dr2','dr3'):
   flags={'same_TIC_matching_'+k:t in common and r[k]==other[t][k] and bool(r[k]),'same_TIC_conflicting_'+k:t in common and r[k]!=other[t][k],'different_TIC_shared_'+k:any(o!=t for v in r[k]for o in rev[k,v])}
   for z,v in flags.items():c[z]+=v;w[z]+=v and t in weak
 out[name]={'public_map_rows':len(other),'exact_TIC_intersection':len(common),'counts':dict(c),'weak_exact_TIC_intersection':len(common&weak),'weak_counts':dict(w)}
print(json.dumps({'scope':'FULL_PUBLIC_MAPS_ONLY; no protected membership inference','source_hashes':[h for f,h in files],'results':out,'physical_cross_release_bridge_certified':False,'protected_access':False,'photometry_access':False,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
