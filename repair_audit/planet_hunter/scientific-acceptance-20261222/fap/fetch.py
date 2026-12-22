import concurrent.futures,csv,hashlib,subprocess,pathlib,sys
root=pathlib.Path(sys.argv[1]);out=root/'fits';out.mkdir(exist_ok=True)
roster=root/'evidence'/'roster.tsv'
assert hashlib.sha256(roster.read_bytes()).hexdigest()=="f207e2fa689d4d7d901542820b3f1725b89dbe5579da8d7126de6d44f4571b8e"
rows=list(csv.DictReader(roster.open(),delimiter='\t'))
def fetch(job):
 r,k=job;sid=int(r['sector'+k]);tic=r['tic'].zfill(16);name=r['file'+k]
 url=f'https://archive.stsci.edu/missions/tess/tid/s{sid:04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+name
 f=out/name
 if not f.exists():subprocess.run(['curl','-fsSL','--max-time','90','--retry','2',url,'-o',str(f)],check=True)
 result=(hashlib.sha256(f.read_bytes()).hexdigest(),f.stat().st_size,url)
 return (r['tic'],k,result)
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex: results={(t,k):v for t,k,v in ex.map(fetch,[(r,k) for r in rows for k in 'AB'])}
import io
f=io.StringIO()
if True:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','sectorA','sectorB','fileA','fileB','shaA','shaB','bytesA','bytesB','urlA','urlB'])
 for r in rows:
  a,b=[results[(r['tic'],k)] for k in 'AB']
  w.writerow([r[x] for x in ('tic','sectorA','sectorB','fileA','fileB')]+[a[0],b[0],a[1],b[1],a[2],b[2]])

path=root/'evidence'/'products.tsv'
payload=f.getvalue()
if path.exists():
 assert path.read_text()==payload, "Pinned FITS product changed"
else:path.write_text(payload)
