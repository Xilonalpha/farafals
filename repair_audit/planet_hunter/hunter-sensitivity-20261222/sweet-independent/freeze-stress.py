from pathlib import Path
import csv,json,hashlib,subprocess,re
D=Path(__file__).parent
stress=D/'stress';stress.mkdir(exist_ok=True)
wanted=['WASP-33 b','WASP-121 b','HAT-P-11 b','KELT-9 b'] # predeclared targeted published stresses, not random
excluded=set(map(int,(D/'excluded-tics.txt').read_text().split()))|{int(r['tic']) for r in csv.DictReader((D/'selection.tsv').open(),delimiter='\t')}
ps={}
for r in json.loads((D/'inputs/planets.json').read_text()):
 if r['pl_name'] not in wanted:continue
 t=int(r['tic_id'].split()[-1])
 if t in excluded:continue
 ps[t]=r
ids=sorted(ps)
(stress/'protocol.txt').write_text('Predeclared named active/phase-curve targets: WASP-33b (pulsations; A&A639 A34), WASP-121b (phase curve DOI10.3847/1538-3881/abd8d2), HAT-P-11b (starspots DOI10.3847/1538-4357/aa8555), KELT-9b (TESS secondary/phase curve, DOI10.3847/1538-3881/ababad and year-two study arXiv2106.02610). Exclude prior TICs; metadata only; select pair with minimal sector gap then earliest. If unavailable no replacement. A-only blind search then separately held-out B, fixed no tuning; separately report these target-specific stresses, not calibration sample. Some hot stars outside published FGKM calibration domain.\n')
found=[];page=1
while True:
 payload={"service":"Mast.Caom.Filtered","format":"json","pagesize":500,"page":page,"params":{"columns":"*","filters":[{"paramName":"obs_collection","values":["TESS"]},{"paramName":"target_name","values":list(map(str,ids))},{"paramName":"provenance_name","values":["SPOC"]}]}}
 f=stress/f'metadata-page{page}.json'
 subprocess.run(['curl','-fsSL','--retry','2','--max-time','90','--data-urlencode','request='+json.dumps(payload,separators=(',',':')),'https://mast.stsci.edu/api/v0/invoke','-o',str(f)],check=True)
 j=json.loads(f.read_text());assert j.get('status')=='COMPLETE',j.get('status')
 found+=j['data'];pages=int(j['paging']['pagesFiltered'])
 if page>=pages:break
 page+=1
products={}
for r in found:
 name=(r.get('dataURL') or '').split('/')[-1];m=re.fullmatch(r'tess\d+-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits',name)
 if not m or r.get('t_exptime')!=120 or r.get('provenance_name')!='SPOC':continue
 s,t=map(int,m.groups())
 if t not in ps:continue
 assert str(r.get('target_name')).strip()==str(t) and int(r['sequence_number'])==s
 products.setdefault(t,{}).setdefault(s,set()).add(name)
rows=[]
for t,r in sorted(ps.items()):
 v={s:next(iter(n)) for s,n in products.get(t,{}).items() if len(n)==1}
 order=sorted(v)
 if len(order)<2: print('insufficient',t,r['pl_name']);continue
 a,b=min(zip(order,order[1:]),key=lambda p:(p[1]-p[0],p[0]))
 rows.append([t,r['pl_name'],r['pl_orbper'],'STRESS_PLANET','STRESS',r['pl_trandep']*10000,a,b,v[a],v[b]])
with (stress/'selection.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow('tic name reference_period class split depth_ppm sectorA sectorB fileA fileB'.split());w.writerows(rows)
(stress/'metadata-sha256.txt').write_text(''.join(f'{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n' for f in sorted(stress.glob('*.json'))))
print((stress/'selection.tsv').read_text())
