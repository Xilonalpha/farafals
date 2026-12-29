from pathlib import Path
import re,hashlib,subprocess,json,concurrent.futures as cf,gzip
root=Path('/tmp/t119');root.mkdir(exist_ok=True)
dest=Path('../../app/src/main/resources/tess120')
def sector(i):
 f=root/f'm{i}'
 url=f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{i}_lc.sh'
 if not f.exists():
  tmp=f.with_suffix('.tmp')
  subprocess.run(['curl','-fsSL','--max-time','45','--retry','1',url,'-o',tmp],check=True)
  tmp.rename(f)
 raw=f.read_bytes()
 names=re.findall(r'(?m)^curl [^\n]*? -o (tess\d{13}-s\d{4}-\d{16}-\d{4}-s_lc\.fits) ',raw.decode())
 assert len(names)>1000 and len(names)==raw.count(b' -o '),(i,len(names),raw.count(b' -o '))
 assert all(n.split('-')[1]==f's{i:04d}' for n in names)
 return dict(sector=i,url=url,sha=hashlib.sha256(raw).hexdigest(),count=len(names)),names
if __name__=='__main__':
 dest.mkdir(parents=True,exist_ok=True)
 meta=[]; buckets=[[] for _ in range(100)]
 with cf.ThreadPoolExecutor(6) as pool:
  for i,job in enumerate([pool.submit(sector,k) for k in range(1,101)],1):
   try:m,names=job.result()
   except Exception as e:raise RuntimeError(f"Missing sector {i}") from e
   m["products_sha256"]=hashlib.sha256("\n".join(sorted(names)).encode()).hexdigest()
   meta.append(m)
   for n in names:buckets[int(n.split('-')[2][-2:])].append(n)
 for i,a in enumerate(buckets):
  (dest/f'{i:02d}.gz').write_bytes(gzip.compress(('\n'.join(sorted(set(a)))+'\n').encode(),6,mtime=0))
 Path('sources.json').write_text(json.dumps(meta,indent=1))
 print(len(meta),sum(m['count'] for m in meta),max(map(len,buckets)))
