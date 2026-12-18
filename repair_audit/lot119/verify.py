from follow import *
sys.path.insert(0,'../lot107')
import pixels,numpy as np
from collections import Counter
m=[r for f in ('manifest','extended','additional') for r in json.load(open(f+'.json'))]
assert len(m)==len({r['sector'] for r in m})==62 and all('sha' in r for r in m)
rows=[r for f in ('follow','extended','additional') for r in map(json.loads,open(f+'.jsonl'))]
assert len(rows)==len({r['sha'] for r in rows})==108
assert {r['file'] for r in rows}=={n for r in m for n in r['files']}
assert all(r['sector']!=initial[r['tic']] and len(r['windows'])==4 for r in rows)
for r in json.load(open('summary.json')):
 s=[z for z in rows if z['tic']==r['tic']]
 assert r['extra']==len(s)
 assert [r['hits']]+r['controls']==[sum(z['windows'][i][1] for z in s) for i in range(4)]
 assert r['covered']==sum(z['windows'][0][0] for z in s)
p=json.load(open('pixels.json'))
for r in p['maps']:
 a,b1,c=pixels.classify(np.array(r['events']),*p['target'])
 assert [a,b1,c]==r['result']
explore=json.load(open('exploratory.json'))['rows']
assert len(explore)==11 and all(r['wave']>r['box'] for r in explore)
print('PASS archived manifest, sector counts, fixed windows, pixel centroids and shape comparisons')
