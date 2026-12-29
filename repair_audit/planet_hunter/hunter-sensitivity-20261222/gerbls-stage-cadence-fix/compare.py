import csv
def rows(f):
 return {r['tic']:r for r in csv.DictReader(open(f),delimiter='\t')}
def bt(f):
 return {r[0]:r for r in csv.reader(open(f),delimiter='\t')}
panel = rows('panel.tsv')
olds=rows('nominees-original.tsv')
new=rows('nominees-patched.tsv')
ref=rows('nominees-no-downsample.tsv')
b0,b1,b2=[bt('B-stage-'+arm+'.tsv') for arm in ['original','patched','no-downsample']]
assert len(panel)==7 and all(set(panel)==set(x) for x in (olds,new,ref,b0,b1,b2))
print('tic\tname\tclassification\toldP\tpatchedP\tnoDsP\toldEpoch\tpatchedEpoch\tnoDsEpoch\toldDur\tpatchedDur\tnoDsDur\toldB\tpatchedB\tnoDsB')
for k,r in panel.items():
 o,n,s=[x[k] for x in (olds,new,ref)]
 for key in ['period','depth','delta_chi2','grid','min_grid','max_grid','sha_grid','native_rows','baseline','flux_depth']:
  assert o[key]==n[key],(k,key,o[key],n[key])
 def b(x):
  d=x[k]; return ':'.join([d[7],d[9]+'/'+d[8],d[10],*d[11:]])
 print(*[k,r['name'],r['class'],o['period'],n['period'],s['period'],o['epoch'],n['epoch'],s['epoch'],o['duration_days'],n['duration_days'],s['duration_days'],*[b(z) for z in (b0,b1,b2)]],sep='\t')
