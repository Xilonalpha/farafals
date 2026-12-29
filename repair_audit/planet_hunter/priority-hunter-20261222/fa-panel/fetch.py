import concurrent.futures,csv,hashlib,subprocess,pathlib,urllib.parse,sys
out=pathlib.Path('.'); (out/'fits').mkdir(exist_ok=True)
assert hashlib.sha256((out/'roster.tsv').read_bytes()).hexdigest()=="fe99ab0c89521370f78d1229d31a7054de1c32943d88693af56edb44e4ca050f"
rows=list(csv.DictReader((out/'roster.tsv').open(),delimiter='\t'))
def fetch(job):
 r,k=job;name=r['file'+k];f=out/'fits'/name
 uri='https://mast.stsci.edu/api/v0.1/Download/file?'+urllib.parse.urlencode({'uri':'mast:TESS/product/'+name})
 try:
  subprocess.run(['curl','-fsSL','--max-time','90','--retry','1',uri,'-o',str(f)+'.part'],check=True)
  b=pathlib.Path(str(f)+'.part').read_bytes();assert b.startswith(b'SIMPLE  =') and len(b)%2880==0
  pathlib.Path(str(f)+'.part').rename(f)
  return r['tic'],k,hashlib.sha256(b).hexdigest(),len(b),uri
 except Exception as e:
  print('UNRESOLVED',r['tic'],k,str(e),file=sys.stderr,flush=True)
  return r['tic'],k,'INVALID',0,uri
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex: results={(t,k):(h,n,u) for t,k,h,n,u in ex.map(fetch,[(r,k) for r in rows for k in 'AB'])}
with (out/'products.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','sectorA','sectorB','fileA','fileB','shaA','shaB','bytesA','bytesB','urlA','urlB'])
 for r in rows:
  a,b=[results[r['tic'],k] for k in 'AB'];w.writerow([r[x] for x in ('tic','sectorA','sectorB','fileA','fileB')]+[a[0],b[0],a[1],b[1],a[2],b[2]])
