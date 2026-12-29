import csv,json
from pathlib import Path
p=Path(__file__).parent
def read(n):return list(csv.DictReader((p/n).open(),delimiter='\t'))
references=read('primary-reference.tsv')
independent=[{'tic':r['tic_id'].split()[1],'planet':r['pl_name'],'period':r['pl_orbper'],'class':'independent'} for r in json.loads((p/'independent-nasa.json').read_text()) if r['pl_name'] in {'LHS 3844 b','TOI-519 b','TOI-6324 b','GJ 367 b'}]
assert len(references)==19 and len(independent)==4
runs={s:read('production-'+s+'.tsv') for s in ('original','lightkurve')}
assert all(len(r)==78 and {x['arm'] for x in r}=={'STANDARD','SHORT_REVIEW','ULTRA_REVIEW'} and len({(x['tic'],x['arm']) for x in r})==78 for r in runs.values())
def match(x,y):
 try:return abs(float(x)/float(y)-1)<=.01
 except (TypeError,ValueError):return False
def flags(r,ref,arm):
 selected=[x for x in r if x['tic']==ref['tic'] and (arm=='union' or x['arm']==arm)]
 raw=[x for x in selected if match(x['peakP'],ref['period'])];f=[x for x in selected if match(x['fitP'],ref['period'])]
 return [bool(raw),bool(f),any(x['A_gate']=='true' for x in f),any(x['B_repeat']=='true' for x in f),any(x['numerical_pass']=='true' for x in f)]
print('cohort\tmethod\tmode\tN\tperiod\tfit\tA\tB\tfull')
for cohort,refs in [('primary',references),('independent',independent)]:
 for method,r in runs.items():
  for mode in ('STANDARD','union'):
   sums=[sum(f[j] for f in [flags(r,ref,mode) for ref in refs]) for j in range(5)]
   print(cohort,method,mode,len(refs),*sums,sep='\t')
# four binary controls; numerical only, catalog veto deliberately outside this comparison.
eb={'20072363','29706981','309658221','53847727'}
for method,r in runs.items():
 found=[(x['tic'],x['arm'],x['fitP']) for x in r if x['tic'] in eb and x['numerical_pass']=='true']
 print('EB',method,len(set(x[0] for x in found)),found,sep='\t')
for ref in references+independent:
 c=flags(runs['original'],ref,'union');l=flags(runs['lightkurve'],ref,'union')
 if c!=l:print('DIFF',ref['planet'],*c,*l,sep='\t')
