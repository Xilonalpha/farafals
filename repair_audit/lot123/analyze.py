import json
from scipy.stats import binomtest
a=list(map(json.loads,open('results.jsonl')))
base={r['tic']:r for r in map(json.loads,open('../lot122/results.jsonl'))}
assert len(a)==len(base)==100 and set(base)=={r['tic'] for r in a}
assert all(r['sector']==base[r['tic']]['sector'] for r in a)
def keep(r,threshold=3,step=2):
 return r['recovered'] and r['sde']>=threshold and all(c>0 and h==0 for c,h in r['hits'][step::step])
for label in ['500','1500','5000','box1500']:
 x=[r[label] if label!='box1500' else base[r['tic']]['injected'] for r in a]
 print(label,'raw',sum(z['recovered'] for z in x))
 for cut in [3,4.0560455766475]:
  for step in [2,1]:
   n=sum(keep(z,cut,step) for z in x)
   ci=binomtest(n,100).proportion_ci()
   print(cut,8//step-1,n,round(ci.low,4),round(ci.high,4))
 if label=='1500':
  pairs=[(keep(base[r['tic']]['injected']),keep(r['1500'])) for r in a]
  print('box only',pairs.count((True,False)),'trapezoid only',pairs.count((False,True)))
natural={r['tic']:r['original'] for r in json.load(open('baseline.json'))}
assert natural.keys()==base.keys()
print('original coincident',sum(r['recovered'] for r in natural.values()))
for label in ['500','1500','5000']:
 failed=[r for r in a if not r[label]['recovered']]
 same=sum(abs(r[label]['p']/natural[r['tic']]['p']-1)<.01 for r in failed)
 print(label,'misses',len(failed),'same peak within 1%',same)
