import json,pathlib,hashlib,urllib.request,urllib.error,concurrent.futures,os
p=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'NATIVE_FRAME_PLAN.json').read_bytes());tree=json.loads((p.parent/'exact-tree.json').read_bytes());assert tree['sha']==plan['index_tree_sha'] and not tree['truncated'];a={x['path'].rsplit('/',1)[1]:x for x in tree['tree'] if x['path'].startswith('app/src/main/resources/tess120/') and len(x['path'].rsplit('/',1)[1])==5 and x['path'].endswith('.gz')};assert len(a)==100 and set(a)=={f'{i:02}.gz' for i in range(100)};out=p/'native-index-raw';out.mkdir(exist_ok=True)
def get(key):
 f=out/key; receipt=out/(key+'.json');assert not receipt.exists() and not f.exists();row={'name':key,'expected_git_sha':a[key]['sha'],'expected_size':a[key]['size']}
 try:
  with urllib.request.urlopen(plan['source']+key,timeout=15) as r:
   row.update(status=r.status,date=r.headers.get('Date'),retry_after=r.headers.get('Retry-After'));b=r.read(262145);assert len(b)<=262144 and len(b)==a[key]['size'];assert hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==a[key]['sha'];f.write_bytes(b);row.update(complete=True,sha256=H(b),bytes=len(b))
 except urllib.error.HTTPError as e:row.update(status=e.code,retry_after=e.headers.get('Retry-After'),complete=False)
 except Exception as e:row.update(error=type(e).__name__,complete=False)
 receipt.write_text(json.dumps(row,sort_keys=True,indent=2)+'\n');return row
all=[];consecutive=0
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as e:
 for i in range(0,100,4):
  batch=list(e.map(get,[f'{j:02}.gz' for j in range(i,i+4)]));all.extend(batch)
  for x in batch:consecutive=0 if x.get('complete') else consecutive+1
  if consecutive>=4 or any(x.get('status')==429 for x in batch):break
print(json.dumps({'scope':plan['scope'],'requested':len(all),'verified':sum(x.get('complete',False) for x in all),'all_receipts':all,'deferred':100-len(all),'protected_roster_access':False,'photometry_downloads':0},sort_keys=True,indent=2))
