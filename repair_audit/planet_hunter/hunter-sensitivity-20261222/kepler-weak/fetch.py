import sys,csv,subprocess,hashlib,concurrent.futures,pathlib
root=pathlib.Path('fits'); side=sys.argv[1]
def fetch(r):
 k=r['kic'].zfill(9); name=r['filename']; target=root/name; temp=root/(name+'.part');
 for host in ['archive.stsci.edu','stdatu.stsci.edu','mast.stsci.edu']:
  from urllib.parse import quote
  url=(f'https://{host}/pub/kepler/lightcurves/{k[:4]}/{k}/{name}') if host!='mast.stsci.edu' else 'https://mast.stsci.edu/api/v0.1/Download/file?uri='+quote('mast:Kepler/url/missions/kepler/lightcurves/'+k[:4]+'/'+k+'/'+name,safe='')
  try:
   subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','35',url,'-o',str(temp)],check=True)
   if temp.stat().st_size%2880!=0 or temp.open('rb').read(8)!=b'SIMPLE  ':continue
   sha=hashlib.sha256(temp.read_bytes()).hexdigest(); temp.replace(target); return '\t'.join(list(r.values())+[sha,str(target.stat().st_size),host])
  except Exception:pass
 return '\t'.join(list(r.values())+['FAIL'])
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
 for row in pool.map(fetch,[r for r in csv.DictReader(open('manifest.tsv'),delimiter='\t') if r['group']==side]): print(row,flush=True)
