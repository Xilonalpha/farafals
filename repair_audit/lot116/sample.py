import re,sys,json,subprocess,hashlib,concurrent.futures as cf
from pathlib import Path
sys.path.insert(0,'../lot108')
import blind as b
root=Path('/tmp/t116');root.mkdir(exist_ok=True)
manifest=root/'sector3.sh'
if not manifest.exists():subprocess.run(['curl','-fsSL','https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_3_lc.sh','-o',manifest],check=True)
sha=lambda x:hashlib.sha256(x).hexdigest()
used={int(n.split('-')[2]) for n in json.load(open('../lot108/selection.json'))['names']}|{25155310,388104525,100100827,150428135}
names=sorted({n for n in re.findall(r'tess\d+-s0003-\d+-\d+-s_lc.fits',manifest.read_text()) if int(n.split('-')[2]) not in used},key=lambda n:sha(('116/'+n).encode()))[:128]
assert len(names)==128
Path('targets.json').write_text(json.dumps([sha(manifest.read_bytes()),names],indent=1))
b.base=root
def run(n):
 f=root/n
 try:
  if not f.exists():subprocess.run(['curl','-fsSL','--retry','1','--max-time','35','https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n,'-o',f],check=True)
  return dict(file=n,sha256=sha(f.read_bytes()),**b.run(n))
 except Exception as e:return dict(file=n,error=repr(e))
if __name__=='__main__':
 with cf.ProcessPoolExecutor(7) as pool,open('results.jsonl','w') as out:
  for r in pool.map(run,names):print(json.dumps(r),file=out,flush=True)
