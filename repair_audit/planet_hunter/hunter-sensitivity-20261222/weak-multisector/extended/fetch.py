import sys,csv,subprocess,hashlib,concurrent.futures,pathlib
from urllib.parse import quote
p=pathlib.Path('.'); root=p/'fits'; side=sys.argv[1]
def fetch(r):
 tic=r['tic'].zfill(16); s=int(r['sector']); name=r['filename']; target=root/name; temp=root/(name+'.part');
 for host in ['archive.stsci.edu','stdatu.stsci.edu','mast.stsci.edu']:
  url=(f'https://{host}/missions/tess/tid/s{s:04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+name) if host!='mast.stsci.edu' else 'https://mast.stsci.edu/api/v0.1/Download/file?uri='+quote('mast:TESS/product/'+name,safe='')
  try:
   subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','60',url,'-o',str(temp)],check=True)
   if temp.stat().st_size%2880!=0 or temp.open('rb').read(8)!=b'SIMPLE  ':continue
   sha=hashlib.sha256(temp.read_bytes()).hexdigest(); temp.replace(target); return '\t'.join(list(r.values())+[sha,str(target.stat().st_size),host])
  except Exception:pass
 return '\t'.join(list(r.values())+['FAIL'])
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
 for row in pool.map(fetch,[r for r in csv.DictReader(open('manifest.tsv'),delimiter='\t') if r['role'][0]==side]): print(row,flush=True)
