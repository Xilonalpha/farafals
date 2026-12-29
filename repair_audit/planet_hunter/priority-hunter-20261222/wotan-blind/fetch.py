from pathlib import Path
from urllib.parse import quote
import csv,sys,subprocess,hashlib,concurrent.futures
base=Path('/tmp/sint-hunter-science'); root=base/'fits'; manifest=base/'wotan-blind/manifest.tsv'
side=sys.argv[1]
def f(row):
 name=row['file'+side];sha=row['sha'+side];target=root/name
 tic=row['tic'].zfill(16); sec=int(row['sector'+side])
 if target.exists() and hashlib.sha256(target.read_bytes()).hexdigest()==sha:return name+' CACHE'
 temp=root/('wotan-blind-'+name+'.partial')
 for host in ['archive.stsci.edu','stdatu.stsci.edu','mast.stsci.edu']:
  url=(f'https://{host}/missions/tess/tid/s{sec:04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+name) if host!='mast.stsci.edu' else 'https://mast.stsci.edu/api/v0.1/Download/file?uri='+quote('mast:TESS/product/'+name,safe='')
  try:
   subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','35',url,'-o',str(temp)],check=True)
   if hashlib.sha256(temp.read_bytes()).hexdigest()==sha:
    temp.replace(target);return name+' OK '+host
  except Exception:pass
 return name+' FAIL'
with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
 for row in pool.map(f,csv.DictReader(manifest.open(),delimiter='\t')):print(row,flush=True)
