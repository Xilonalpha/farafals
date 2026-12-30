import pathlib,json,hashlib,urllib.request,urllib.error,os,time
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'NEXT_FROZEN.json').read_bytes();plan=json.loads(raw);assert H((P/'NEXT_PLAN.json').read_bytes())==plan['policy_sha256'];receipts=[]
for x in plan['chosen_order']:
 s=x['sector'];url=x['url'];mark=P/f'S{s:03}.REQUEST_STARTED'
 with os.fdopen(os.open(mark,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600),'w')as f:f.write(H(url.encode()))
 row={'sector':s,'provider':'cdpp','url':url};t=time.monotonic()
 try:
  with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SINTESYS public astronomy precision metadata research'}),timeout=45)as f:
   row.update(http=f.status,content_type=f.headers.get('Content-Type'),length=f.headers.get('Content-Length'));b=f.read(12000001)
  assert len(b)<=12000000 and row['http']==200
  if row['length']is not None:assert int(row['length'])==len(b)
  assert b.startswith(b'# TESS ROOT MEAN SQUARE')and f'Sector: {s};  Native Cadence: 2-min;'.encode()in b[:1000]
  p=P/f'cdpp-S{s:03}.csv';p.write_bytes(b);assert H(p.read_bytes())==H(b)
  row.update(bytes=len(b),sha256=H(b),elapsed_s=round(time.monotonic()-t,3),status='DOWNLOADED')
 except urllib.error.HTTPError as e:row.update(http=e.code,status='HTTP_FAILURE',retry_after=e.headers.get('Retry-After'))
 except Exception as e:row.update(status='UNVERIFIED',error_type=type(e).__name__)
 receipts.append(row);(P/'NEXT_ACQUISITION.json').write_text(json.dumps({'freeze_sha256':H(raw),'receipts':receipts},sort_keys=True,indent=2)+'\n');print(row,flush=True)
 if row['status']!='DOWNLOADED':break
