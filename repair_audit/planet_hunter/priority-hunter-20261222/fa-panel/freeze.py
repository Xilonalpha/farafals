import csv, math, hashlib, gzip, pathlib, re, json, urllib.parse, urllib.request, sys
from collections import defaultdict
repo=pathlib.Path(sys.argv[1]); out=pathlib.Path(sys.argv[2])
sha=lambda b:hashlib.sha256(b).hexdigest()
url='https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':"select tid,toi,pl_orbper,pl_tranmid,pl_trandurh,pl_trandep,rowupdate,tfopwg_disp from toi where tfopwg_disp='FA' order by tid,toi",'format':'json'})
raw=urllib.request.urlopen(url,timeout=60).read()
rows=json.loads(raw);assert isinstance(rows,list) and rows and all(r['tfopwg_disp']=='FA' for r in rows)
(out/'toifa.json').write_bytes(raw)
counts=json.loads(urllib.request.urlopen('https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':"select count(*) as n from toi where tfopwg_disp='FA'",'format':'json'}),timeout=60).read())
assert counts[0]['n']==len(rows),(counts,len(rows))
print('Catalog count',len(rows),'sha',sha(raw),flush=True)
by=defaultdict(list)
for r in rows:by[int(r['tid'])].append(r)
pattern=re.compile(rb'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
excluded=set()
for p in (repo/'repair_audit').rglob('*'):
 if not p.is_file() or p.stat().st_size>30_000_000: continue
 try: b=p.read_bytes()
 except OSError: continue
 excluded.update(int(m.group(2)) for m in pattern.finditer(b))
for p in pathlib.Path('/tmp/sint-hunter-science/fits').glob('*.fits'):
 m=pattern.search(p.name.encode())
 if m:excluded.add(int(m.group(2)))
pairs=[(3,4),(9,10),(14,15),(20,21),(27,28),(40,41),(54,55),(76,77),(89,90)]
sids={s for pair in pairs for s in pair}
products=defaultdict(lambda:defaultdict(set));h=hashlib.sha256()
for p in sorted((repo/'app/src/main/resources/tess120').glob('*.gz')):
 b=p.read_bytes();h.update(p.name.encode()+b'\0'+hashlib.sha256(b).digest())
 for m in pattern.finditer(gzip.decompress(b)):
  s,t=map(int,m.groups())
  if s in sids and t in by and t not in excluded:products[t][s].add(m[0].decode())
print('Index SHA',h.hexdigest(),flush=True)
records=[]
for a,b in pairs:
 candidates=[t for t,group in products.items() if t not in excluded and len(group[a])==len(group[b])==1 and len(by[t])==1 and all(isinstance(by[t][0][k],(int,float)) and math.isfinite(by[t][0][k]) and by[t][0][k]>0 for k in ('pl_orbper','pl_tranmid'))]
 if not candidates:
  print('empty',a,b,flush=True);continue
 t=min(candidates,key=lambda t:sha(f'SINTESYS_EXTERNAL_FA_20261222|{a}|{b}|{t}'.encode()))
 excluded.add(t);r=by[t][0]
 records.append([t,a,b,next(iter(products[t][a])),next(iter(products[t][b])),r['toi'],r['pl_orbper'],r['pl_tranmid'],r['pl_trandurh'],r['pl_trandep'],r['rowupdate'],len(candidates)])
with (out/'roster.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','sectorA','sectorB','fileA','fileB','toi','period','epoch','durationh','depthppm','rowupdate','eligible']);w.writerows(records)
print((out/'roster.tsv').read_text());print('roster SHA',sha((out/'roster.tsv').read_bytes()))
