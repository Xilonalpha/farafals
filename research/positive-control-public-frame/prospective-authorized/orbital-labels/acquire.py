import urllib.request,urllib.parse,urllib.error,hashlib,json,pathlib
p=pathlib.Path(__file__).parent;plan=json.loads((p/'PLAN.json').read_bytes());receipts=[]
for kind in ['count','rows']:
 q=plan['query_'+kind];u='https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':q,'format':'csv'})
 r={'kind':kind,'query':q};f=p/(kind+'.csv');assert not f.exists()
 try:
  with urllib.request.urlopen(u,timeout=60) as rr:
   r.update(status=rr.status,date=rr.headers.get('Date'),content_type=rr.headers.get('Content-Type'),retry_after=rr.headers.get('Retry-After'))
   b=rr.read(plan['max_bytes']+1);assert len(b)<=plan['max_bytes'];f.write_bytes(b);r.update(complete=True,bytes=len(b),sha256=hashlib.sha256(b).hexdigest())
 except urllib.error.HTTPError as e:r.update(status=e.code,retry_after=e.headers.get('Retry-After'),complete=False)
 except Exception as e:r.update(error=type(e).__name__,complete=False)
 receipts.append(r);(p/'RECEIPTS.json').write_text(json.dumps(receipts,indent=2,sort_keys=True)+'\n')
 if not r.get('complete'):break
print(json.dumps(receipts,indent=2))
