import concurrent.futures,hashlib,subprocess
from pathlib import Path
D=Path(__file__).parent
ids={x.split('\t')[0] for x in (D/'timing.tsv').read_text().splitlines()[1:] if 'KOI_CUMULATIVE' in x}
rows=[x.split('\t') for side in 'AB' for x in (D/f'{side}-receipts.tsv').read_text().splitlines() if x.split('\t')[0] in ids]
assert len(rows)==24
def get(r):
 t,role,s,name,sha,size,host=r
 f=D/'fits'/name
 if not f.exists():
  id16=t.zfill(16);url='https://stpubdata.s3.amazonaws.com/tess/public/tid/s'+s.zfill(4)+'/'+'/'.join(id16[i:i+4] for i in range(0,16,4))+'/'+name
  subprocess.run(['curl','-fsSL','--max-time','90','--retry','2',url,'-o',str(f)],check=True)
 assert f.stat().st_size==int(size) and hashlib.sha256(f.read_bytes()).hexdigest()==sha
 print(t,role,name,'verified',flush=True)
with concurrent.futures.ThreadPoolExecutor(6) as pool:list(pool.map(get,rows))
