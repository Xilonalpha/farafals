"""Reuse previous verified reference-only join, aggregate geometry only."""
from pathlib import Path
import collections, contextlib, hashlib, io, json, sys
root=Path(__file__).resolve().parents[2]
p=root/'reference-outcome-custody'/'audit_reference_scores.py'
source=p.read_bytes()
assert hashlib.sha256(source).hexdigest()== '65ac8136a2ff23575cee4cabbdbe5b90808db9e4b231f874f5ea781812ff1985'
source=source.decode().split('# Complete deterministic analysis; B zeros are stored state codes, not measured scores.')[0]
sys.argv=[str(p),'--reference-dir',sys.argv[1]]
g={'__file__':str(p),'__name__':'_reference_join'}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(source,str(p),'exec'),g)
rows=g['rows']; assert len(rows)==19956
pairs=collections.defaultdict(dict)
for r in rows:
    assert r['side'] not in pairs[r['tic']]
    pairs[r['tic']][r['side']]=(r['sector'], *r['det'])
assert len(pairs)==9978 and all(set(x)=={'A','B'} for x in pairs.values())
counts=collections.Counter((p['A'],p['B']) for p in pairs.values())
h=collections.Counter(counts.values()); assert len(counts)==517 and max(counts.values())==164
assert sum(k*v for k,v in h.items())==9978
out={'scope':'REFERENCE_ONLY_AGGREGATE_GEOMETRY_NOT_NULL','join_source_sha256':hashlib.sha256(p.read_bytes()).hexdigest(),'blocks':len(counts),'targets':len(pairs),'block_size_histogram':dict(sorted(h.items())),'protected_access':False,'null_certified':0}
print(json.dumps(out,sort_keys=True,indent=2))
