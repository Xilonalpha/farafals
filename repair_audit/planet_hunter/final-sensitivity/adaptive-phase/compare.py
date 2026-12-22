import csv, collections
from pathlib import Path
w=Path(__file__).parent
def read(p):return list(csv.DictReader(p.open(),delimiter='\t'))
prior={x['tic']:x for p in (w.parent/'hunter-compare/repair_audit/planet_hunter/final-sensitivity/corrected.tsv',w.parent/'hunter-diagnosis/paired-corrected.tsv') for x in read(p) if x['arm']=='STANDARD'}
after={x['tic']:x for x in read(w/'fine-standard.tsv')}
assert len(prior)==26 and set(prior)==set(after)
refs=read(w.parent/'compare-out/reference.tsv')
def match(row,p,key):
 try:return abs(float(row[key])-p)/p<=.01
 except (TypeError,ValueError):return False
m=collections.defaultdict(list)
for project in (prior,after):
 for x in refs:
  row=project[x['tic']];p=float(x['period'])
  fit=match(row,p,'fitP')
  m[id(project)].append((match(row,p,'peakP'),fit,fit and row['B_repeat']=='true',fit and row['numerical_pass']=='true'))
print('Original direct matches (peak, fit, B repeat, numerical pass), before→after:')
for g in (prior,after):
 print([sum(z[i] for z in m[id(g)]) for i in range(4)])
print('TIC\tP before\tP after\tSDE before\tSDE after\tB before\tB after\tB control before\tB control after\tnumeric before\tnumeric after\tclass')
for x in read(w/'manifest.tsv')[::2]:
 t=x['tic'];a=prior[t];b=after[t]
 assert [a[k] for k in ('nA','nB','min','max')]==[b[k] for k in ('nA','nB','min','max')]
 def v(r,k):
  return f"{r['Bsupport']}/{r['Bcovered']} {r['Bstatus']}" if k=='B' else r[k]
 print(t,*(v(r,k) for k in ('peakP','SDE','B','Bcontrol','numerical_pass') for r in (a,b)),x['class'],sep='\t')
