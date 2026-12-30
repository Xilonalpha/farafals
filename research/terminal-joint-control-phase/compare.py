import collections,csv,json,pathlib,hashlib
p=pathlib.Path(__file__).parent
def read(n):
 r={}
 for x in csv.reader((p/n).open(),delimiter='\t'):
  k=tuple(x[:4]);assert k not in r;r[k]=None if x[5]=='UNAVAILABLE'else float(x[7])
 assert len(r)==882;return r
a,b,c,d=map(read,['a.tsv','b.tsv','a.joint.tsv','b.joint.tsv'])
old={k:(a[k],b[k])for k in a if a[k]is not None and b[k]is not None}
new={k:(c[k],d[k])for k in c if c[k]is not None and d[k]is not None}
assert set(old)==set(new) and len(old)==867
out={}
for z in [3,5]:
 for sign in [1,-1]:
  o={k for k,v in old.items()if min(sign*x for x in v)>=z}
  n={k for k,v in new.items()if min(sign*x for x in v)>=z}
  out[f'{"positive" if sign==1 else "negative"}_z{z}']={'original':len(o),'joint':len(n),'overlap':len(o&n),'removed':len(o-n),'added':len(n-o)}
print(json.dumps({'scope':'OBSERVED_EXACT_SAME_ROUTE_PHASE_THRESHOLD_DIAGNOSTIC_NOT_FAP','paired_finite':len(old),'same_phase_tails':out,'input_sha256':{n:hashlib.sha256((p/n).read_bytes()).hexdigest()for n in ['a.tsv','b.tsv','a.joint.tsv','b.joint.tsv']},'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
