from extra import *
from collections import Counter
old=list(map(json.loads,open('../lot119/follow.jsonl')))
new=list(map(json.loads,open('extra.jsonl')))
assert set(names)=={r['file'] for r in new}
rows=old+new
assert len(rows)==len(set((r['tic'],r['sector']) for r in rows))==164
assert all(r['sector']!=initial[r['tic']] and len(r['windows'])==4 for r in rows)
summary=[]
for tic in targets:
 a=[v for v in rows if v['tic']==tic]
 intervals=sorted(tuple(v['baseline']) for v in a)
 assert all(u[1]<v[0] for u,v in zip(intervals,intervals[1:]))
 h=[sum(v['windows'][i][1] for v in a) for i in range(4)]
 c=sum(v['windows'][0][0] for v in a)
 status='missing' if not a else 'control' if max(h[1:]) else 'uncovered' if c==0 else 'absent' if not h[0] else 'partial' if h[0]<c else 'single' if c==1 else 'repeated'
 summary.append(dict(tic=tic,sectors=len(a),covered=c,hits=h,status=status))
print(Counter(r['status'] for r in summary))
print([r for r in summary if r['hits'][0]])
Path('combined.json').write_text(json.dumps(summary,indent=1))
