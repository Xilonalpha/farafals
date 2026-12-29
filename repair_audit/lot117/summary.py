import json
a=[json.loads(line) for f in ('injected.jsonl','paired.jsonl') for line in open(f)]
assert len(a)==len({(r['tic'],r['ppm']) for r in a})==512
assert len({(r['tic'],r['P'],r['E']) for r in a})==128
for ppm in [500,1500,5000,10000,None]:
 x=[r for r in a if not ppm or ppm==r['ppm']]
 assert all(not r['high'] or r['old'] for r in x)
 print(ppm,len(x),sum(r['old'] for r in x),sum(r['high'] for r in x))
