from pathlib import Path
import hashlib,subprocess,re,sys,json,concurrent.futures,urllib.parse
base=Path(__file__).resolve().parent
def get(url):
 return subprocess.check_output(['curl','-fsSL','-m','70',url])
if __name__=='__main__':
 manifest=get('https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_3_lc.sh')
 names=set(re.findall(r'tess2018263035959-s0003-\d{16}-0123-s_lc.fits',manifest.decode()))
 picked=sorted(names,key=lambda n:hashlib.sha256(('SINTESYS108-'+n).encode()).hexdigest())[:16]
 assert len(picked)==16
 assert picked==json.loads((base/'selection.json').read_text())['names']
 (base/'selection-refresh.json').write_text(json.dumps(dict(manifest_sha256=hashlib.sha256(manifest).hexdigest(),population=len(names),names=picked),indent=2))
 def download(n):
  path=base/n
  if not path.exists():path.write_bytes(get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n))
  print(n,path.stat().st_size,flush=True)
 with concurrent.futures.ThreadPoolExecutor(4) as pool:list(pool.map(download,picked))
