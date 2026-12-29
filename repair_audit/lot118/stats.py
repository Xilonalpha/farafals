from survey import *
a=list(map(json.loads,open('survey.jsonl')))
assert len(a)==len({r['tic'] for r in a})==96
assert {r['file'] for r in a}==set(json.load(open('names.json')))
assert not {r['tic'] for r in a}&used
for s in [1,2,4,29,30,31,None]:
 rows=[r for r in a if not s or r['sector']==s]
 assert len(rows)==(16 if s else 96)
 for k in ['real','null','injected']:
  x=[r[k] for r in rows if k in r]
  assert all(not z[4] or z[3] for z in x)
  print(s,k,len(x),sum(z[3] for z in x),sum(z[4] for z in x))
