import pathlib as P,json,hashlib as H,urllib.request as U,urllib.parse as Q,urllib.error,time,os
p=P.Path(__file__).parent; sha=lambda x:H.sha256(x).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes()); raw=(p/'REQUESTS.json').read_bytes();assert sha(raw)==plan['requests_sha256']
receipts=[]
for i,req in enumerate(json.loads(raw),1):
 body=json.dumps(req,separators=(',',':')).encode(); fd=os.open(p/f'chunk{i:02}.REQUEST_STARTED',os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600)
 with os.fdopen(fd,'w')as f:f.write(sha(body))
 t=time.monotonic();rec={'chunk':i,'request_sha256':sha(body)}
 try:
  r=U.Request('https://mast.stsci.edu/api/v0/invoke',data=Q.urlencode({'request':body.decode()}).encode(),headers={'Content-Type':'application/x-www-form-urlencoded','User-Agent':'SINTESYS public astronomy metadata audit'})
  with U.urlopen(r,timeout=70)as f:
   x=f.read(4*1024*1024+1);rec.update(http=f.status,content_type=f.headers.get('Content-Type'),retry_after=f.headers.get('Retry-After'))
  rec.update(bytes=len(x),elapsed_s=round(time.monotonic()-t,3));assert len(x)<=4*1024*1024
  (p/f'chunk{i:02}.json').write_bytes(x);rec['sha256']=sha(x);j=json.loads(x);assert j['status']=='COMPLETE';q=j.get('paging') or {};rec.update(rows=len(j['data']),paging=q)
  assert q.get('pagesFiltered',1)==1 and q.get('rowsFiltered',len(j['data']))==len(j['data'])
  rec['outcome']='COMPLETE'
 except urllib.error.HTTPError as e:rec.update(outcome='HTTP_FAILURE',http=e.code,retry_after=e.headers.get('Retry-After'))
 except Exception as e:rec.update(outcome='UNVERIFIED',error_type=type(e).__name__)
 receipts.append(rec);(p/'ACQUISITION.json').write_text(json.dumps({'receipts':receipts,'complete':len(receipts)==7 and all(x['outcome']=='COMPLETE'for x in receipts)},sort_keys=True,indent=2)+'\n')
 print({k:v for k,v in rec.items() if k in ['chunk','http','bytes','rows','outcome','error_type','elapsed_s']},flush=True)
 if rec['outcome']!='COMPLETE':break
 time.sleep(2)
