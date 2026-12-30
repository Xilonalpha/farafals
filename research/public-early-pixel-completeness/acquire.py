import pathlib,json,hashlib,urllib.request,urllib.error,os,time
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw);receipts=[]
for s in plan['sectors']:
 url=f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{s}_tp.sh';mark=P/f'S{s}.REQUEST_STARTED'
 with os.fdopen(os.open(mark,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600),'w')as f:f.write(H(url.encode()))
 row={'sector':s,'url':url};t=time.monotonic()
 try:
  with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SINTESYS public astronomy pixel metadata audit'}),timeout=45)as f:
   row.update(http=f.status,content_type=f.headers.get('Content-Type'),length=f.headers.get('Content-Length'));b=f.read(10485761)
  assert len(b)<=10485760 and row['http']==200
  if row['length']is not None:assert int(row['length'])==len(b)
  assert b.startswith(b'#!/bin/sh\n')
  path=P/f'S{s}-TP.txt';path.write_bytes(b);assert H(path.read_bytes())==H(b)
  row.update(bytes=len(b),sha256=H(b),elapsed_s=round(time.monotonic()-t,3),status='DOWNLOADED')
 except urllib.error.HTTPError as e:row.update(http=e.code,status='HTTP_FAILURE',retry_after=e.headers.get('Retry-After'))
 except Exception as e:row.update(status='UNVERIFIED',error_type=type(e).__name__)
 receipts.append(row);(P/'ACQUISITION.json').write_text(json.dumps({'plan_sha256':H(raw),'receipts':receipts},sort_keys=True,indent=2)+'\n');print(row,flush=True)
 if row['status']!='DOWNLOADED':break
