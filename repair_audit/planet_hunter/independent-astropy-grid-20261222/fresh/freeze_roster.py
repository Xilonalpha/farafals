import concurrent.futures,csv,hashlib,json,re,subprocess,sys,urllib.parse
from pathlib import Path
out=Path(sys.argv[1]); repo=Path(sys.argv[2]); data=Path(sys.argv[3])
out.mkdir(exist_ok=True,parents=True);data.mkdir(exist_ok=True,parents=True)
inputs=out/'inputs';inputs.mkdir(exist_ok=True)
def get(url,f):
 if not f.exists():
  temp=f.with_suffix(f.suffix+'.part')
  subprocess.run(['curl','-fsSL','--max-time','90','--retry','2',url,'-o',str(temp)],check=True)
  temp.replace(f)
 return f
q="select pl_name,tic_id,pl_orbper,pl_trandep from pscomppars where tran_flag=1 and tic_id is not null and pl_orbper>=0.6 and pl_orbper<8 and pl_trandep is not null and pl_trandep>0 order by tic_id asc"
allq="select distinct tic_id from pscomppars where tic_id is not null order by tic_id asc"
urls=[('planets.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':q,'format':'json'})),('all-hosts.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':allq,'format':'json'})),('eb.csv','https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv')]+[(f'sector{s}.sh',f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{s}_lc.sh') for s in range(1,27)]
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:list(pool.map(lambda x:get(x[1],inputs/x[0]),urls))
excluded=set()
for path in (repo/'repair_audit').rglob('*.tsv'):
 if 'independent-astropy-grid-20261222/fresh' in str(path):continue
 try:
  txt=path.read_text()
  excluded.update(int(x) for x in re.findall(r'tess\d+-s\d{4}-(\d{16})-\d{4}-s_lc\.fits',txt))
  for r in csv.DictReader(txt.splitlines(),delimiter='\t'):
   for field in ('tic','TIC','tic_id','ticId'):
    if field in r and r[field] and str(r[field]).split()[-1].isdigit():excluded.add(int(str(r[field]).split()[-1]))
 except (UnicodeError,csv.Error):continue
idx={}
for sect in range(1,27):
 found={}
 for n in re.findall(r'tess\d+-s\d{4}-\d{16}-\d{4}-s_lc\.fits',(inputs/f'sector{sect}.sh').read_text()):
  found.setdefault(int(n.split('-')[2]),set()).add(n)
 idx[sect]={t:next(iter(v)) for t,v in found.items() if len(v)==1}
def pair(t):
 for s in range(1,26):
  if t in idx[s] and t in idx[s+1]:return (s,s+1)
ebs={int(x['tess_id']):x for x in csv.DictReader((inputs/'eb.csv').open()) if x['period'] and .6<=float(x['period'])<8}
allp={int(r['tic_id'].split()[-1]) for r in json.loads((inputs/'all-hosts.json').read_text()) if str(r['tic_id']).split()[-1].isdigit()}
P=json.loads((inputs/'planets.json').read_text()); rank=lambda t:hashlib.sha256(f'SINTESYS-ASTROPY-FULL-GRID-20261222:{t}'.encode()).hexdigest()
chosen=[];used=set()
for label,lo,hi in [('WEAK',0,100),('MODERATE',100,10000),('DEEP',10000,float('inf'))]:
 eligible={}
 for r in P:
  try:t=int(r['tic_id'].split()[-1]);dep=r['pl_trandep']*10000
  except (ValueError,TypeError):continue
  if t in excluded or t in used or t in ebs or not pair(t) or not lo<=dep<hi:continue
  eligible.setdefault(t,[]).append(r)
 print(label,'eligible',len(eligible),flush=True)
 for t in sorted(eligible,key=rank)[:3]:
  r=sorted(eligible[t],key=lambda q:q['pl_name'])[0];chosen.append([t,r['pl_name'],r['pl_orbper'],label,r['pl_trandep']*10000,*pair(t)]);used.add(t)
for label,fn in [('EB_DETACHED',lambda v:v<.5),('EB_OTHER',lambda v:v>=.5)]:
 cand=[t for t,r in ebs.items() if t not in excluded and t not in allp and t not in used and pair(t) and r['morph_coeff'] and fn(float(r['morph_coeff']))]
 print(label,'eligible',len(cand),flush=True)
 for t in sorted(cand,key=rank)[:3]:chosen.append([t,f'EB TIC {t}',ebs[t]['period'],label,'',*pair(t)]);used.add(t)
with (out/'selection.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow('tic name reference_period class depth_ppm sectorA sectorB fileA fileB'.split())
 for t,l,p,c,d,a,b in chosen:w.writerow([t,l,p,c,d,a,b,idx[a][t],idx[b][t]])
(out/'input-sha256.txt').write_text(''.join(f'{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n' for f in sorted(inputs.iterdir()) if f.is_file()))
(out/'excluded-tics.txt').write_text('\n'.join(map(str,sorted(excluded)))+'\n')
print('frozen selected',len(chosen), 'previous exclusions',len(excluded),flush=True)
# Fetch only after selected roster is written, do not replace targets.
def pair_fetch(x):
 t,l,p,c,d,a,b=x; ident=str(t).zfill(16); files=[]
 for s in (a,b):
  name=idx[s][t];url=f'https://archive.stsci.edu/missions/tess/tid/s{s:04d}/'+'/'.join(ident[i:i+4] for i in range(0,16,4))+'/'+name
  path=get(url,data/name);files.append((name,hashlib.sha256(path.read_bytes()).hexdigest()))
 return [t,a,b,files[0][0],files[1][0],files[0][1],files[1][1],l,p,c]
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool: rows=list(pool.map(pair_fetch,chosen))
with (out/'manifest.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow('tic sectorA sectorB fileA fileB shaA shaB name reference_period class'.split());w.writerows(rows)
