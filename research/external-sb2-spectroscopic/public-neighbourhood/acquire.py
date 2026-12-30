"""One bounded public catalogue crossmatch, no repeated pages."""
import pathlib,json,urllib.request,urllib.parse,urllib.error,hashlib,time,os
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes());rb=(P/'REQUEST.json').read_bytes();assert H(rb)==plan['request_sha256'];req=json.loads(rb)
receipts=[];max_pages=12;total_bytes=0;endpoint=plan['endpoint'];schema=None;rows_total=None
for i in range(1,max_pages+1):
 req['page']=i;body=json.dumps(req,separators=(',',':')).encode();marker=P/f'page{i:02}.REQUEST_STARTED';fd=os.open(marker,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
 with os.fdopen(fd,'wb')as f:f.write(H(body).encode())
 t=time.monotonic();rec={'page':i,'request_sha256':H(body)}
 try:
  r=urllib.request.Request(endpoint,data=urllib.parse.urlencode({'request':body.decode()}).encode(),headers={'Content-Type':'application/x-www-form-urlencoded','User-Agent':'SINTESYS public astronomy metadata audit'})
  with urllib.request.urlopen(r,timeout=70)as f:
   x=f.read(8*1024*1024+1);rec.update(http=f.status,content_type=f.headers.get('Content-Type'),server_date=f.headers.get('Date'),retry_after=f.headers.get('Retry-After'))
  rec.update(bytes=len(x),elapsed_s=round(time.monotonic()-t,3));assert len(x)<=8*1024*1024;total_bytes+=len(x);assert total_bytes<=48*1024*1024
  (P/f'page{i:02}.json').write_bytes(x);rec['sha256']=H(x);q=json.loads(x);assert q['status']=='COMPLETE';p=q['paging'];assert p['page']==i;fields=[f['name']for f in q['fields']];assert len(fields)==len(set(fields));assert len(q['data'])<=1000
  if schema is None:schema=fields;rows_total=p['rowsFiltered'];pages=p['pagesFiltered'];assert p['rows']==p['rowsTotal']==rows_total
  else:assert schema==fields and p['rowsFiltered']==rows_total and p['pagesFiltered']==pages
  rec.update(outcome='COMPLETE_PAGE',rows=len(q['data']),total_rows=rows_total,total_pages=pages)
 except urllib.error.HTTPError as e:rec.update(outcome='HTTP_FAILURE',http=e.code,retry_after=e.headers.get('Retry-After'))
 except Exception as e:rec.update(outcome='UNVERIFIED',error_type=type(e).__name__)
 receipts.append(rec);(P/'ACQUISITION.json').write_text(json.dumps(dict(receipts=receipts,total_bytes=total_bytes,complete=bool(rec.get('outcome')=='COMPLETE_PAGE'and i==pages)),sort_keys=True,indent=2)+'\n');print({k:v for k,v in rec.items()if k in ('page','http','outcome','rows','total_rows','total_pages','elapsed_s','error_type')},flush=True)
 if rec.get('outcome')!='COMPLETE_PAGE' or i>=pages:break
 time.sleep(2)
