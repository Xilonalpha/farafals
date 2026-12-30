import collections,csv,json,pathlib,hashlib
p=pathlib.Path(__file__).parent
def read(n):
 r={}
 for x in csv.reader(n.open(),delimiter='\t'):
  k=tuple(x[:4]);assert k not in r;r[k]=None if x[5]=='UNAVAILABLE'else float(x[7])
 assert len(r)==882;return r
a,b,c,d=map(read,[p.parent/'terminal-joint-control-phase/a.joint.tsv',p.parent/'terminal-joint-control-phase/b.joint.tsv',p/'a.estimable.tsv',p/'b.estimable.tsv'])
old={k:(a[k],b[k])for k in a if a[k]is not None and b[k]is not None}
new={k:(c[k],d[k])for k in c if c[k]is not None and d[k]is not None}
assert len(old)==867
both=set(old)&set(new);out={}
for z in [3,5]:
 for sign in [1,-1]:
  o={k for k,v in old.items()if min(sign*x for x in v)>=z}
  n={k for k,v in new.items()if min(sign*x for x in v)>=z}
  out[f'{"positive" if sign==1 else "negative"}_z{z}']={'original':len(o),'joint':len(n),'same_pair_retained':len(o&n),'old_now_unavailable':len(o-set(new)),'old_now_measured_below':len(o&set(new)-n),'new_above_from_previous_measured':len(n&set(old)-o),'new_above_from_previous_unavailable':len(n-set(old))}
  assert len(o)==len(o&n)+len(o-set(new))+len(o&set(new)-n)
  assert len(n)==len(o&n)+len(n&set(old)-o)+len(n-set(old))
  breakdown={}
  for ds in ('2','3','4'):
   for model in ('0','1','2'):
    oo={k for k in o if k[0]==ds and k[2]==model};nn={k for k in n if k[0]==ds and k[2]==model}
    breakdown[ds+'_'+model]={'original':len(oo),'retained':len(oo&nn),'unavailable':len(oo-set(new)),'measured_below':len(oo&set(new)-nn),'new_above':len(nn-oo)}
  out[f'{"positive" if sign==1 else "negative"}_z{z}']['by_dataset_model']=breakdown
print(json.dumps({'scope':'A_ONLY_CATALOGUE_NUISANCE_COMPARISON_NOT_CALIBRATION','old_paired_finite':len(old),'catalogue_paired_finite':len(new),'identical_finite_pair_intersection':len(both),'same_phase_tails':out,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
