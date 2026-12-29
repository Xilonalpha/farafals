import concurrent.futures,csv,hashlib,gzip,pathlib, re,sys,urllib.request
from collections import defaultdict
repo=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2]);out.mkdir(exist_ok=True)
sha=lambda b:hashlib.sha256(b).hexdigest()
pairs=[(3,4),(5,6),(9,10),(14,15),(20,21),(27,28)]
pat=re.compile(rb'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
excluded={152561354,141974066,399841395,307433518}
for p in (repo/'repair_audit').rglob('*'):
 if not p.is_file() or p.stat().st_size>30_000_000: continue
 try:b=p.read_bytes()
 except OSError:continue
 excluded.update(int(m.group(2)) for m in pat.finditer(b))
(out/'excluded.txt').write_text(''.join(f'{t}\n' for t in sorted(excluded)))
sids={s for pair in pairs for s in pair}
products=defaultdict(lambda:defaultdict(set));h=hashlib.sha256()
for p in sorted((repo/'app/src/main/resources/tess120').glob('*.gz')):
 b=p.read_bytes();h.update(p.name.encode()+b'\0'+hashlib.sha256(b).digest())
 for m in pat.finditer(gzip.decompress(b)):
  s,t=map(int,m.groups())
  if s in sids and t not in excluded:products[s][t].add(m[0].decode())
print('Index SHA',h.hexdigest(),flush=True)
def orbits(s):
 u=f'https://heasarc.gsfc.nasa.gov/docs/tess/sector{s}_summary.html'
 b=urllib.request.urlopen(u,timeout=60).read()
 text=b.decode();z=text.index('Cadence #'); body=text[z:text.index('</table>',z)]
 rows=re.findall(r'<td[^>]*>\s*([0-9]+)\s*</td>\s*<td[^>]*>[^<]+</td>\s*<td[^>]*>\s*([0-9]+)\s*[-–]\s*([0-9]+)\s*</td>',body)
 assert len(rows)==2,(s,rows)
 a,b0=(tuple(map(int,r)) for r in rows);assert a[1]<a[2]<b0[1]<b0[2],(s,rows)
 return [s,*a,*b0,sha(b),u]
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex:bounds=list(ex.map(orbits,sorted(sids)))
with (out/'bounds.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['sector','orbit1','c1start','c1end','orbit2','c2start','c2end','pageSHA256','source']);w.writerows(bounds)
records=[]
for a,b in pairs:
 candidates=[t for t in products[a].keys() & products[b].keys() if t not in excluded and len(products[a][t])==len(products[b][t])==1]
 candidates.sort(key=lambda t:sha(f'SINTESYS_ORBIT_NULL_20261222|{a}|{b}|{t}'.encode()))
 assert len(candidates)>=60
 for i,t in enumerate(candidates[:60]):
  excluded.add(t);records.append([t,a,b,next(iter(products[a][t])),next(iter(products[b][t])), 'CALIBRATION' if i<10 else 'VALIDATION',i+1,len(candidates)])
with (out/'roster.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','sectorA','sectorB','fileA','fileB','split','rank','pool']);w.writerows(records)
print('frozen',len(records),'sha',sha((out/'roster.tsv').read_bytes()),'bounds_sha',sha((out/'bounds.tsv').read_bytes()),flush=True)
