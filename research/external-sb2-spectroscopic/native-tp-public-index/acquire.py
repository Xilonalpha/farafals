import pathlib,json,hashlib,urllib.request,urllib.error,os,time
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes());receipts=[]
for s in plan['selected_sectors']:
 url=plan['url_template'].format(sector=s);mark=P/f'S{s}.REQUEST_STARTED'
 with os.fdopen(os.open(mark,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600),'w')as f:f.write(H(url.encode()))
 rec={'sector':s,'url':url};t=time.monotonic()
 try:
  req=urllib.request.Request(url,headers={'User-Agent':'SINTESYS public astronomy metadata audit'})
  with urllib.request.urlopen(req,timeout=60)as f:
   rec.update(http=f.status,content_type=f.headers.get('Content-Type'),length=f.headers.get('Content-Length'))
   b=f.read(10*1024*1024+1)
  assert len(b)<=10*1024*1024 and rec['http']==200
  (P/f'S{s}.sh.txt').write_bytes(b);rec.update(bytes=len(b),sha256=H(b),elapsed_s=round(time.monotonic()-t,3),outcome='PUBLIC_INDEX_BYTES_RETAINED')
 except urllib.error.HTTPError as e:rec.update(http=e.code,outcome='HTTP_FAILURE',retry_after=e.headers.get('Retry-After'))
 except Exception as e:rec.update(outcome='UNVERIFIED',error_type=type(e).__name__)
 receipts.append(rec);(P/'ACQUISITION.json').write_text(json.dumps({'receipts':receipts},sort_keys=True,indent=2)+'\n');print(rec,flush=True)
 if rec['outcome']!='PUBLIC_INDEX_BYTES_RETAINED':break
