#!/usr/bin/env python3
"""Read pinned SPOC product names only; never execute archive scripts or infer planet labels."""
import collections
import gzip
import hashlib
import pathlib
import re
import sys
root = pathlib.Path(sys.argv[1] if len(sys.argv)>1 else '.')
pattern = re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
pairs = {'SOUTH_3_30': ((3,4),(5,30)), 'SOUTH_9_12': ((9,10),(11,12))}
wanted = {s for groups in pairs.values() for g in groups for s in g}
rows = {s: collections.defaultdict(set) for s in wanted}
source_hash = hashlib.sha256()
paths = sorted(root.glob('app/src/main/resources/tess120/*.gz'))
assert len(paths)==100
for p in paths:
    source_hash.update(p.name.encode()+b'\0'+hashlib.sha256(p.read_bytes()).digest())
    with gzip.open(p,'rt') as f:
        for line in f:
            m = pattern.fullmatch(line.strip())
            if m and int(m[1]) in wanted:
                rows[int(m[1])][int(m[2])].add(m[0])
print('source digest (sorted filename+NUL+raw32-byte sha256)',source_hash.hexdigest(),len(paths))
sets={s:{k for k,v in m.items() if k>0 and len(v)==1} for s,m in rows.items()}
for s in sorted(sets):
    print('sector',s,'unique',len(sets[s]),'ambiguous',sum(len(v)>1 for v in rows[s].values()))
for name,(a,b) in pairs.items():
    old=set.intersection(*(sets[s] for s in a+b))
    new=set.union(*(sets[s] for s in a)) & set.union(*(sets[s] for s in b))
    extra=new-old
    digest=hashlib.sha256(('\n'.join(map(str,sorted(extra)))+'\n').encode()).hexdigest()
    patterns=sorted(collections.Counter((sum(t in sets[s] for s in a),sum(t in sets[s] for s in b)) for t in new).items())
    print(name,'strict',len(old),'paired',len(new),'additional',len(extra),'extra_sha256',digest,'A/B counts',patterns)
    ranked=sorted(extra,key=lambda x: hashlib.sha256(f'SINTESYS_AB_EXPANSION_20261222|{name}|{x}'.encode()).digest())[:3]
    for tic in ranked:
        print(tic,';'.join(next(iter(rows[s][tic]))for s in a if tic in sets[s]),';'.join(next(iter(rows[s][tic]))for s in b if tic in sets[s]))
