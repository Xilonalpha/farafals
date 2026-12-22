import os,pathlib,csv,hashlib,subprocess
from urllib.parse import quote
root=pathlib.Path(os.environ['FITS_DIR']);root.mkdir(parents=True,exist_ok=True)
for r in csv.DictReader(open(pathlib.Path(__file__).parent/'manifest.tsv'),delimiter='\t'):
 p=root/r['fileA']; sha=r['shaA']
 if p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==sha:continue
 tic=r['tic'].zfill(16); sec=int(r['sectorA'])
 tmp=root/(r['fileA']+'.partial')
 for host in ['archive.stsci.edu','stdatu.stsci.edu','mast.stsci.edu']:
  url=(f'https://{host}/missions/tess/tid/s{sec:04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+r['fileA']) if host!='mast.stsci.edu' else 'https://mast.stsci.edu/api/v0.1/Download/file?uri='+quote('mast:TESS/product/'+r['fileA'],safe='')
  try:
   subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','60',url,'-o',str(tmp)],check=True)
   if hashlib.sha256(tmp.read_bytes()).hexdigest()==sha:tmp.replace(p);break
  except Exception:pass
 else:raise RuntimeError('No source provided expected exact FITS: '+r['fileA'])
 print(r['fileA'],sha)
