"""Reconcile successful page one locally; request only new distinct pages."""
import pathlib,json,urllib.request,urllib.parse,urllib.error,hashlib,time,os,math
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes());rb=(P/'REQUEST.json').read_bytes();assert H(rb)==plan['request_sha256'];req=json.loads(rb)
initial=(P/'ACQUISITION.json').read_bytes();ac=json.loads(initial);assert len(ac['receipts'])==1 and ac['receipts'][0]['http']==200 and ac['receipts'][0]['error_type']=='AssertionError'
first=(P/'page01.json').read_bytes();old=ac['receipts'][0];assert H(first)==old['sha256']=='5aa6eed81101d4ef6bfdb9fbb1556e740acf06f17f7fe10c65cd2aa6e3ec4ebf'
q=json.loads(first);p=q['paging'];assert q['status']=='COMPLETE'and p=={'page':1,'pageSize':1000,'pagesFiltered':7,'rows':1000,'rowsFiltered':6525,'rowsTotal':6525}
schema=[f['name']for f in q['fields']];assert len(schema)==len(set(schema))==155
total_rows=6525;pages=7;total_bytes=len(first);centers=req['data']['data'];pairs=set()
def verify(q,i):
 assert q['status']=='COMPLETE'and [f['name']for f in q['fields']]==schema
 p=q['paging'];assert p['page']==i and p['pageSize']==1000 and p['pagesFiltered']==pages and p['rowsFiltered']==p['rowsTotal']==total_rows and p['rows']==len(q['data'])==min(1000,total_rows-(i-1)*1000)
 for r in q['data']:
  n=r['query_ordinal'];g=r['MatchID'];assert type(n)is int and 0<=n<len(centers)and type(g)is int and 0<g<2**63 and (n,g)not in pairs
  c=centers[n];assert abs(c['ra']-r['ra'])<1e-10 and abs(c['dec']-r['dec'])<1e-10 and 0<=r['distanceArcMin']<=1.0000001
  pairs.add((n,g))
verify(q,1);rec=dict(page=1,request_sha256=old['request_sha256'],sha256=H(first),bytes=len(first),rows=1000,http=200,total_rows=total_rows,total_pages=pages,outcome='COMPLETE_PAGE_RECONCILED_WITHOUT_RETRY')
receipts=[rec];P.joinpath('PAGE1_PAGINATION_CORRECTION.json').write_text(json.dumps({'prior_receipt_sha256':H(initial),'page1_sha256':H(first),'error':'local assertion incorrectly equated per-page paging.rows to rowsTotal; documented paging page 1 contains 1000 of 6525 rows, now fully verified locally','retry_sent':False,'original_query_unchanged':True},sort_keys=True,indent=2)+'\n')
for i in range(2,pages+1):
 req['page']=i;body=json.dumps(req,separators=(',',':')).encode();marker=P/f'page{i:02}.REQUEST_STARTED';fd=os.open(marker,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
 with os.fdopen(fd,'wb')as f:f.write(H(body).encode())
 t=time.monotonic();rec={'page':i,'request_sha256':H(body)}
 try:
  r=urllib.request.Request(plan['endpoint'],data=urllib.parse.urlencode({'request':body.decode()}).encode(),headers={'Content-Type':'application/x-www-form-urlencoded','User-Agent':'SINTESYS public astronomy metadata audit'})
  with urllib.request.urlopen(r,timeout=70)as f:
   x=f.read(8*1024*1024+1);rec.update(http=f.status,content_type=f.headers.get('Content-Type'),server_date=f.headers.get('Date'),retry_after=f.headers.get('Retry-After'))
  rec.update(bytes=len(x),elapsed_s=round(time.monotonic()-t,3));assert len(x)<=8*1024*1024;total_bytes+=len(x);assert total_bytes<=48*1024*1024
  (P/f'page{i:02}.json').write_bytes(x);rec['sha256']=H(x);q=json.loads(x);verify(q,i);rec.update(outcome='COMPLETE_PAGE',rows=len(q['data']),total_rows=total_rows,total_pages=pages)
 except urllib.error.HTTPError as e:rec.update(outcome='HTTP_FAILURE',http=e.code,retry_after=e.headers.get('Retry-After'))
 except Exception as e:rec.update(outcome='UNVERIFIED',error_type=type(e).__name__)
 receipts.append(rec);(P/'ACQUISITION_FINAL.json').write_text(json.dumps(dict(receipts=receipts,total_bytes=total_bytes,unique_pairs=len(pairs),complete=bool(rec.get('outcome')=='COMPLETE_PAGE'and i==pages and len(pairs)==total_rows)),sort_keys=True,indent=2)+'\n');print({k:v for k,v in rec.items()if k in ('page','http','outcome','rows','elapsed_s','error_type')},flush=True)
 if rec.get('outcome')!='COMPLETE_PAGE':break
 time.sleep(2)
