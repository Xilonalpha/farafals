from calibrate import *
from scipy.stats import binomtest
a=list(map(json.loads,open('results.jsonl')))
assert len(a)==len({r['tic'] for r in a})==100
assert sorted(r['sector'] for r in a)==list(range(1,101))
assert sorted(r['file'] for r in a)==sorted(json.load(open('names.json')))
assert not any('error' in r for r in a)
if '--raw' in sys.argv:
 for r in a:assert sha((root/r['file']).read_bytes())==r['sha']
print('refiltered',sum(r['removed']>0 for r in a))
for mode in ['null','injected']:
 x=[r[mode] for r in a]
 for cut in (3,4.0560455766475):
  selected=[r for r in x if r['sde']>=cut and (r['passes'] if mode=='null' else r['recovered'])]
  print(mode,cut,'selected',len(selected))
  for step in (2,1):
   w=[r['hits'][step::step] for r in selected]
   covered=[z for z in w if all(c>0 for c,h in z)]
   flagged=sum(any(h for c,h in z) for z in w)
   retained=sum(not any(h for c,h in z) for z in covered)
   ci=binomtest(retained,len(a)).proportion_ci()
   print('controls',len(range(step,8,step)),'flagged',flagged,'incomplete',len(w)-len(covered),'retained',retained,'95%',round(ci.low,4),round(ci.high,4))
