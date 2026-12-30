import csv,json,pathlib,hashlib
p=pathlib.Path(__file__).parent
out={}
for s in ('a','b'):
 n=s+'.full.tsv';m=s+'.estimable.tsv';a=list(csv.reader((p/n).open(),delimiter='\t'));b=list(csv.reader((p/m).open(),delimiter='\t'));assert len(a)==len(b)==882
 same=recovered=unavailable=0
 for u,v in zip(a,b):
  assert u[:5]==v[:5]
  if u[5]!='UNAVAILABLE':assert u==v;same+=1
  elif v[5]!='UNAVAILABLE':recovered+=1
  else:unavailable+=1
 out[s]={'original_measured_unchanged':same,'recovered_exact_zero_column':recovered,'unavailable_both':unavailable,'full_sha256':hashlib.sha256((p/n).read_bytes()).hexdigest(),'estimable_sha256':hashlib.sha256((p/m).read_bytes()).hexdigest()}
assert out['a']['original_measured_unchanged']==744 and out['a']['recovered_exact_zero_column']==135 and out['b']['original_measured_unchanged']==870
print(json.dumps({'scope':'EXACT_ZERO_NUISANCE_COLUMN_OMISSION_REPRODUCIBILITY','counts':out,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
