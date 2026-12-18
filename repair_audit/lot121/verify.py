from pathlib import Path
import json,hashlib
d=Path(__file__).resolve().parent
a=json.loads((d/'eight.json').read_text())
old=[r for name in ['lot119/follow.jsonl','lot120/extra.jsonl'] for r in map(json.loads,open(d.parent/name))]
key=lambda r:(r['tic'],r['sector'])
index={key(r):r for r in a}
assert len(index)==len(a)==len(old)==164
for v in old:
 w=index[key(v)]['windows']
 assert len(w)==8 and w[::2]==v['windows']
 assert all(0<=y<=x for x,y in w)
 if v['tic']==121090407 and v['sector']==4:assert hashlib.sha256((d/'121090407.fits').read_bytes()).hexdigest()==v['sha']
targets=sorted({v['tic'] for v in a})
totals={tic:[sum(v['windows'][i][1] for v in a if v['tic']==tic) for i in range(8)] for tic in targets}
print('targets',len(targets),'controls 3',sum(any(z[2::2]) for z in totals.values()),'controls 7',sum(any(z[1:]) for z in totals.values()))
print('new flags',[tic for tic,z in totals.items() if not any(z[2::2]) and any(z[1:])])
print('all phase totals',[sum(z[i] for z in totals.values()) for i in range(8)])
assert totals[309618860]==[10,0,0,0,0,2,45,49]
