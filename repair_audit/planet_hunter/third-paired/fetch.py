import csv, subprocess, concurrent.futures,hashlib
from pathlib import Path
p=Path(__file__).parent
rows=list(csv.DictReader((p/'selection.tsv').open(),delimiter='\t'))
def fetch(job):
 r,side=job;name=r['file'+side];tic=r['tic'].zfill(16);s=int(r['sector'+side]); uri=f'https://archive.stsci.edu/missions/tess/tid/s{s:04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+name
 f=p/'data'/name
 if not f.exists():
  tmp=f.with_suffix('.part');subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','90','--retry','2',uri,'-o',str(tmp)],check=True);tmp.replace(f)
 sha=hashlib.sha256(f.read_bytes()).hexdigest();return (r['tic'],side,name,sha)
with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
 result=list(pool.map(fetch,[(r,s) for r in rows for s in ('A','B')]))
with (p/'FITS_SHA256.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','side','file','sha256']);w.writerows(result)
