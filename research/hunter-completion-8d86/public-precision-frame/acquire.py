"""Public complete metadata only. No private target list is read or transmitted."""
import concurrent.futures,hashlib,json,os,subprocess,threading,time
from pathlib import Path
p=Path(__file__).parent;raw=(p/'PLAN.json').read_bytes();H=lambda b:hashlib.sha256(b).hexdigest();assert H(raw)=='7815b1468d5ff0e69640a114cf4011ffd6653a72d6160f12778bf1f7ec9e6db1';plan=json.loads(raw);d=p/'raw';d.mkdir(exist_ok=True)
lock=threading.Lock();stop={'targetlist':False,'cdpp':False};failure={'targetlist':0,'cdpp':0}
def atom(path,v):
 tmp=path.with_suffix('.tmp');tmp.write_text(json.dumps(v,sort_keys=True,indent=2)+'\n');os.replace(tmp,path)
def job(provider,entry):
 sector=entry['sector'];stem=f'{provider}-S{sector:03}';body=d/(stem+'.csv');receipt=d/(stem+'.json');header=d/(stem+'.headers')
 if receipt.exists():
  r=json.loads(receipt.read_text())
  if body.exists() and H(body.read_bytes())==r.get('sha256') and r.get('status')=='DOWNLOADED':return r
  # Treat non-success previous receipts as evidence; never retry implicitly.
  return r
 with lock:
  if stop[provider]:return {'provider':provider,'sector':sector,'status':'DEFERRED_PROVIDER_STOP'}
 url=entry[provider+'_url'];tmp=body.with_suffix('.part');start=time.time()
 proc=subprocess.run(['curl','-fLsS','--max-time','35','--max-filesize','12000000','--retry','0','-D',str(header),'-o',str(tmp),'--write-out','%{http_code}',url],capture_output=True,text=True)
 code=proc.stdout.strip();r={'provider':provider,'sector':sector,'url':url,'curl_exit':proc.returncode,'http_code':code,'elapsed_s':round(time.time()-start,3),'status':'UNAVAILABLE_OR_INVALID'}
 if header.exists():
  b=header.read_bytes();r['headers_sha256']=H(b)
  r['safe_response_headers']=[x for x in b.decode(errors='replace').splitlines() if x.lower().startswith(('http/','date:','content-length:','content-type:','last-modified:','etag:','retry-after:'))]
 if proc.returncode==0 and code=='200' and tmp.exists() and tmp.stat().st_size>100:
  b=tmp.read_bytes();r['sha256']=H(b);r['bytes']=len(b)
  if b.lstrip().startswith(b'<'):
   r['status']='UNEXPECTED_MARKUP'
  elif provider=='cdpp' and entry.get('prior_cdpp_sha256') and r['sha256']!=entry['prior_cdpp_sha256']:
   r['status']='PRIOR_SHA_MISMATCH'
  else:r['status']='DOWNLOADED'
  os.replace(tmp,body)
 if tmp.exists():
  r['partial_bytes']=tmp.stat().st_size;r['partial_sha256']=H(tmp.read_bytes())
 atom(receipt,r)
 with lock:
  if r['status']=='DOWNLOADED':failure[provider]=0
  else:failure[provider]+=1
  if code=='429' or failure[provider]>=3:stop[provider]=True
  print(provider,sector,r['status'],code,'bytes',r.get('bytes',0),flush=True)
 return r
# Two concurrent calls per provider: independent rate cap.
with concurrent.futures.ThreadPoolExecutor(2) as t,concurrent.futures.ThreadPoolExecutor(2) as c:
 fs=[t.submit(job,'targetlist',e) for e in plan['entries']]+[c.submit(job,'cdpp',e) for e in plan['entries']]
 results=[f.result() for f in concurrent.futures.as_completed(fs)]
atom(p/'ACQUISITION.json',{'scope':plan['scope'],'plan_sha256':H(raw),'results':sorted(results,key=lambda x:(x['provider'],x['sector']))})
print('ACQUISITION COMPLETE',len(results),flush=True)
