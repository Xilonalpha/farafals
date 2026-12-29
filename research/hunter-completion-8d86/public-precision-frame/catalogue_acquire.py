import json, hashlib, pathlib, urllib.request, urllib.parse, urllib.error, time
p=pathlib.Path(__file__).parent; raw=(p/'CATALOG_FRAME_PLAN.json').read_bytes(); plan=json.loads(raw); out=p/'catalogue-raw';out.mkdir(exist_ok=True)
receipts=[]
for table,queries in plan['tables'].items():
 for kind,q in queries.items():
  f=out/f'{table}-{kind}.csv'; h=out/f'{table}-{kind}.receipt.json'; assert not f.exists() and not h.exists()
  row={'table':table,'kind':kind,'query':q};
  try:
   url='https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':q,'format':'csv'})
   with urllib.request.urlopen(url,timeout=60) as r:
    row.update(status=r.status,content_type=r.headers.get('Content-Type'),date=r.headers.get('Date'),retry_after=r.headers.get('Retry-After'))
    n=0; sha=hashlib.sha256()
    with f.open('xb') as w:
     while True:
      b=r.read(65536)
      if not b:break
      n+=len(b)
      if n>8*1024*1024: raise ValueError('metadata resource cap; incomplete')
      w.write(b);sha.update(b)
    row.update(bytes=n,sha256=sha.hexdigest(),complete_transfer=True)
  except urllib.error.HTTPError as e:row.update(status=e.code,retry_after=e.headers.get('Retry-After'),complete_transfer=False)
  except Exception as e:row.update(error=type(e).__name__,complete_transfer=False)
  h.write_text(json.dumps(row,sort_keys=True,indent=2)+'\n');receipts.append(row)
  if row.get('status')==429:break
 if receipts[-1].get('status')==429:break
print(json.dumps(receipts,sort_keys=True,indent=2))
