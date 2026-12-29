from follow import *
import numpy as np
from collections import Counter
def audit(rows):
 results=[]
 for tic,r in targets.items():
  series=[v for v in rows if v['tic']==tic and 'windows' in v]
  intervals=sorted(tuple(v['baseline']) for v in series)
  assert all(a[1]<c[0] for a,c in zip(intervals,intervals[1:]))
  for v in series:
   assert v['sector']!=initial[tic] and sha((root/v['file']).read_bytes())==v['sha']
  covered=sum(v['windows'][0][0] for v in series)
  hits=sum(v['windows'][0][1] for v in series)
  controls=[sum(v['windows'][j][1] for v in series) for j in (1,2,3)]
  status='missing' if not series else 'no_coverage' if not covered else 'control' if max(controls) else 'absent' if not hits else 'partial' if hits<covered else 'single' if hits==1 else 'repeated'
  results.append(dict(tic=tic,initial=initial[tic],extra=len(series),covered=covered,hits=hits,controls=controls,status=status,high=r['high']))
 return results
def shape(v):
 tic=v['tic'];r=targets[tic]
 t,y,e=b.read(root/v['file'],tic,v['sector'])
 phase=(t-r['epoch'])/r['period']
 mask=abs(phase-np.rint(phase))<r['half']
 if not mask.any() or mask.all() or y.var()==0:return None
 def fit(X):
  M=np.column_stack([np.ones(len(t)),*X])
  return float(1-np.var(y-M@np.linalg.lstsq(M,y,rcond=None)[0])/np.var(y))
 wave=max(fit([np.cos(2*k*np.pi*phase),np.sin(2*k*np.pi*phase)]) for k in [1,2])
 return dict(tic=tic,sector=v['sector'],depth_ppm=float(1e6*(y[~mask].mean()-y[mask].mean())),box_r2=fit([mask]),wave_r2=wave)
if __name__=='__main__':
 rows=[r for name in ['follow','extended','additional'] for r in map(json.loads,open(name+'.jsonl'))]
 assert len(rows)==len(set((r['tic'],r['sector']) for r in rows))
 a=audit(rows)
 print(len(rows),Counter(r['status'] for r in a))
 print([r for r in a if r['hits']])
 Path('summary.json').write_text(json.dumps(a,indent=2))
 Path('shape.json').write_text(json.dumps([shape(r) for r in rows if 'windows' in r and any(z['hits'] and z['tic']==r['tic'] for z in a)],indent=2))
