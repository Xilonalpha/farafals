import concurrent.futures,csv,hashlib,json,re,subprocess,sys,urllib.parse
from pathlib import Path
src=Path(sys.argv[1]);out=Path(sys.argv[2]); data=Path(sys.argv[3])
out.mkdir(exist_ok=True,parents=True);data.mkdir(exist_ok=True,parents=True)
excluded=set(map(int,(src/'excluded-tics.txt').read_text().split()))|{int(r['tic']) for r in csv.DictReader(open(src/'selection.tsv'),delimiter='\t')}
ebs={int(x['tess_id']) for x in csv.DictReader((src/'inputs/eb.csv').open())}
ps={}
for r in json.loads((src/'inputs/planets.json').read_text()):
 t=int(r['tic_id'].split()[-1])
 if t in excluded or t in ebs or not 0<r['pl_trandep']*10000<100:continue
 ps.setdefault(t,[]).append(r)
ids=sorted(ps)
def query(ids):
 found=[]; page=1
 while True:
  payload={"service":"Mast.Caom.Filtered","format":"json","pagesize":500,"page":page,"params":{"columns":"*","filters":[{"paramName":"obs_collection","values":["TESS"]},{"paramName":"target_name","values":list(map(str,ids))},{"paramName":"provenance_name","values":["SPOC"]}]}}
  f=out/f'{ids[0]}-page{page}.json'
  if not f.exists():
   subprocess.run(['curl','-fsSL','--retry','2','--max-time','90','--data-urlencode','request='+json.dumps(payload,separators=(',',':')),'https://mast.stsci.edu/api/v0/invoke','-o',str(f)],check=True)
  j=json.loads(f.read_text());assert j.get('status')=='COMPLETE',j.get('status')
  rows=j['data'];found+=rows
  pages=int(j['paging']['pagesFiltered'])
  print('MAST',ids[0],page,pages,len(rows),flush=True)
  if page>=pages:break
  page+=1
 return found
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
 raw=[r for group in pool.map(query,[ids[i:i+20] for i in range(0,len(ids),20)]) for r in group]
products={}
for r in raw:
 name=(r.get('dataURL') or '').split('/')[-1];m=re.fullmatch(r'tess\d+-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits',name)
 if not m or r.get('t_exptime')!=120 or r.get('provenance_name')!='SPOC':continue
 s,t=map(int,m.groups())
 if t not in ps:continue
 assert str(r.get('target_name')).strip()==str(t) and int(r['sequence_number'])==s
 products.setdefault(t,{}).setdefault(s,set()).add(name)
eligible={}
for t,values in products.items():
 v={s:next(iter(n)) for s,n in values.items() if len(n)==1}
 order=sorted(v)
 if len(order)>=2:
  a,b=min(zip(order,order[1:]),key=lambda p:(p[1]-p[0],p[0]))
  eligible[t]=(a,b,v[a],v[b])
rank=lambda t:hashlib.sha256(f'SINTESYS-ASTROPY-FULL-GRID-20261222:{t}'.encode()).hexdigest()
selection=[]
for t in sorted(eligible,key=rank)[:3]:
 r=sorted(ps[t],key=lambda q:q['pl_name'])[0];a,b,fa,fb=eligible[t]
 selection.append([t,a,b,fa,fb,r['pl_name'],r['pl_orbper'],r['pl_trandep']*10000])
with (out/'selection.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow('tic sectorA sectorB fileA fileB name reference_period depth_ppm'.split());w.writerows(selection)
(out/'metadata-sha256.txt').write_text(''.join(f'{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n' for f in sorted(out.glob('*.json'))))
print('queried',len(ids),'eligible',len(eligible),'frozen',len(selection),flush=True)
def fetch(r):
 t,a,b,fa,fb,name,p,d=r; hashes=[]
 for n in (fa,fb):
  f=data/n
  subprocess.run(['curl','-fsSL','--retry','2','--max-time','90','https://mast.stsci.edu/api/v0.1/Download/file?uri='+urllib.parse.quote('mast:TESS/product/'+n,safe=''),'-o',str(f)],check=True)
  hashes.append(hashlib.sha256(f.read_bytes()).hexdigest())
 return [t,a,b,fa,fb,*hashes,name,p,'WEAK']
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool: rows=list(pool.map(fetch,selection))
with (out/'manifest.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow('tic sectorA sectorB fileA fileB shaA shaB name reference_period class'.split());w.writerows(rows)
