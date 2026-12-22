import csv,hashlib,subprocess,concurrent.futures
from pathlib import Path
p=Path(__file__).parent
manifest=p.parent/'hunter-compare/repair_audit/planet_hunter/final-sensitivity/independent/paired-manifest.tsv'
rows=[r for r in csv.DictReader(manifest.open(),delimiter='\t') if r['tic'] in ('410153553','53847727')]
def fetch(r):
 tic=r['tic'].zfill(16);s=int(r['sector']);name=r['file'];f=p/'data'/name
 uri=f'https://archive.stsci.edu/missions/tess/tid/s{s:04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+name
 if not f.exists():
  tmp=f.with_suffix('.part');subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','90','--retry','2',uri,'-o',str(tmp)],check=True);tmp.replace(f)
 assert hashlib.sha256(f.read_bytes()).hexdigest()==r['sha256']
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(fetch,rows))
with (p/'old-controls.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','sectorA','sectorB','fileA','fileB','shaA','shaB'])
 for t in {r['tic'] for r in rows}:
  a,b=sorted([r for r in rows if r['tic']==t],key=lambda r:r['role'])
  w.writerow([t,a['sector'],b['sector'],a['file'],b['file'],a['sha256'],b['sha256']])
