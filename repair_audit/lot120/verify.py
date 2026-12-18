from build import *
import sys
meta=json.load(open('sources.json'))
assert [r['sector'] for r in meta]==list(range(1,101))
per={i:[] for i in range(1,101)}
products=0;stars=0
for k in range(100):
 names=gzip.open(dest/f'{k:02d}.gz','rt').read().splitlines()
 assert names==sorted(set(names))
 ids=set()
 for n in names:
  assert re.fullmatch(r'tess\d{13}-s\d{4}-\d{16}-\d{4}-s_lc\.fits',n)
  _,s,tic,_,_=n.split('-')
  assert int(tic)>0 and int(tic[-2:])==k
  ids.add(tic)
  per[int(s[1:])].append(n)
 stars+=len(ids);products+=len(names)
for m in meta:
 i=m['sector']
 assert len(per[i])==m['count']
 digest=hashlib.sha256('\n'.join(sorted(per[i])).encode()).hexdigest()
 if '--compare' in sys.argv:
  original,names=sector(i)
  assert original['sha']==m['sha'] and sorted(names)==sorted(per[i])
 if '--seal' in sys.argv:m['products_sha256']=digest
 else:assert digest==m['products_sha256']
if '--seal' in sys.argv:Path('sources.json').write_text(json.dumps(meta,indent=1))
print(products,stars)
