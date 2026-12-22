import concurrent.futures,csv,hashlib,json,re,subprocess,sys,urllib.parse,os
from pathlib import Path
out=Path(__file__).parent; repo=Path('/workspace/scratch/a1e1e1b875ba/repo'); inputs=out/'inputs';inputs.mkdir(exist_ok=True)
def get(url,f):
 if not f.exists():
  temp=f.with_suffix(f.suffix+'.part')
  subprocess.run(['curl','-fsSL','--max-time','90','--retry','2',url,'-o',str(temp)],check=True)
  temp.replace(f)
 return f
q="select pl_name,tic_id,pl_orbper,pl_trandep,st_teff,st_logg,sy_tmag from pscomppars where tran_flag=1 and tic_id is not null and pl_orbper>=0.6 and pl_orbper<10 and pl_trandep is not null and pl_trandep>0 order by tic_id asc"
allq="select distinct tic_id from pscomppars where tic_id is not null order by tic_id asc"
urls=[('planets.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':q,'format':'json'})),('all-hosts.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':allq,'format':'json'})),('eb.csv','https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv')]+[(f'sector{s}.sh',f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{s}_lc.sh') for s in range(1,27)]
(out/'protocol.txt').write_text('Fresh SWEET challenge, frozen BEFORE FITS: official NASA PSCompPars confirmed transiting planets and MAST TESS-EBs v1, primary mission 120s unique products; excludes all prior TICs identified in repair_audit TSV and FITS-name references in JSON/md/txt. Four strata chosen by SHA256 fixed seed, first 4 distinct each (2 calibration/2 holdout); planet FGKM-like proxy 3000<=Teff<=7200, logg>=4, Tmag<=12, two sectors; EBs detached (<0.5 morphology) vs other, no known planet host. EBs Tmag<=12. Named phase-curve/pulsation stress controls selected from published TESS studies, if disjoint and two sectors; separate, never used to estimate rates. Pair uses earliest two available distinct sectors, no replacement after freeze. A-only Astropy blind BLS, 0.6-10d, common duration bank 20/40/80/160/320min, auto frequency grid. Freeze nominees before B downloads. Original ExoVetter/LEO exact source; published criterion LEO >15 and P<10 only comparison, no threshold learned. No promotion or veto from limited controls. Class labels used only for stratification/evaluation, not detection.\n')
with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:list(pool.map(lambda x:get(x[1],inputs/x[0]),urls))
excluded=set()
for path in (repo/'repair_audit').rglob('*'):
 if not path.is_file() or path.suffix not in {'.tsv','.json','.md','.txt'} or path.stat().st_size>30_000_000: continue
 try:
  txt=path.read_text()
  excluded.update(int(x) for x in re.findall(r'tess\d+-s\d{4}-(\d{16})-\d{4}-s_(?:lc|tp)\.fits',txt))
  if path.suffix=='.tsv':
   for r in csv.DictReader(txt.splitlines(),delimiter='\t'):
    for field in ('tic','TIC','tic_id','ticId'):
     if field in r and r[field] and str(r[field]).split()[-1].isdigit():excluded.add(int(str(r[field]).split()[-1]))
 except (UnicodeError,csv.Error):continue
idx={}
for sect in range(1,27):
 found={}
 for n in re.findall(r'tess\d+-s\d{4}-\d{16}-\d{4}-s_lc\.fits',(inputs/f'sector{sect}.sh').read_text()):found.setdefault(int(n.split('-')[2]),set()).add(n)
 idx[sect]={t:next(iter(v)) for t,v in found.items() if len(v)==1}
def pair(t):
 sectors=[s for s in idx if t in idx[s]]
 return tuple(sectors[:2]) if len(sectors)>=2 else None
eb_rows={}
for r in csv.DictReader((inputs/'eb.csv').open()):
 try:
  t=int(r['tess_id'])
  if int(r['signal_id'])!=1 or 'Light Curve File' not in r['source']:continue
  if not .6<=float(r['period'])<10 or float(r['Tmag'])>12: continue
  eb_rows.setdefault(t,r)
 except (ValueError,TypeError):continue
allp={int(r['tic_id'].split()[-1]) for r in json.loads((inputs/'all-hosts.json').read_text()) if str(r['tic_id']).split()[-1].isdigit()}
P=json.loads((inputs/'planets.json').read_text())
rank=lambda t:hashlib.sha256(f'SINTESYS-SWEET-FRESH-V1:{t}'.encode()).hexdigest()
chosen=[];used=set()
def eligible(r):
 try:
  t=int(r['tic_id'].split()[-1]);dep=r['pl_trandep']*10000
  return t,dep
 except (ValueError,TypeError,AttributeError):return None
stress={'WASP-121 b','WASP-33 b','WASP-100 b','WASP-111 b','WASP-72 b','WASP-122 b','KELT-9 b','WASP-12 b','HAT-P-11 b','Kepler-17 b','CoRoT-2 b'}
for r in P:
 if r['pl_name'] not in stress:continue
 val=eligible(r)
 if not val:continue
 t,dep=val
 if t in excluded or t in used or t in eb_rows or not pair(t):continue
 chosen.append([t,r['pl_name'],r['pl_orbper'],'STRESS_PLANET','STRESS',dep,*pair(t)]);used.add(t)
for label,lo,hi in [('PLANET_SHALLOW',0,3000),('PLANET_DEEP',3000,float('inf'))]:
 eligible_rows={}
 for r in P:
  val=eligible(r)
  if not val:continue
  t,dep=val
  try:domain=3000<=float(r['st_teff'])<=7200 and float(r['st_logg'])>=4 and float(r['sy_tmag'])<=12
  except (ValueError,TypeError):continue
  if not domain or t in excluded or t in used or t in eb_rows or not pair(t) or not lo<=dep<hi:continue
  eligible_rows.setdefault(t,[]).append(r)
 print(label,'eligible',len(eligible_rows),flush=True)
 for j,t in enumerate(sorted(eligible_rows,key=rank)[:4]):
  r=sorted(eligible_rows[t],key=lambda q:q['pl_name'])[0];chosen.append([t,r['pl_name'],r['pl_orbper'],label,'CAL' if j%2==0 else 'HOLDOUT',r['pl_trandep']*10000,*pair(t)]);used.add(t)
for label,fn in [('EB_DETACHED',lambda v:v<.5),('EB_OTHER',lambda v:v>=.5)]:
 cand=[t for t,r in eb_rows.items() if t not in excluded and t not in allp and t not in used and pair(t) and r['morph_coeff'] and fn(float(r['morph_coeff']))]
 print(label,'eligible',len(cand),flush=True)
 for j,t in enumerate(sorted(cand,key=rank)[:4]):chosen.append([t,f'EB TIC {t}',eb_rows[t]['period'],label,'CAL' if j%2==0 else 'HOLDOUT','',*pair(t)]);used.add(t)
with (out/'selection.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow('tic name reference_period class split depth_ppm sectorA sectorB fileA fileB'.split())
 for t,l,p,c,split,d,a,b in chosen:w.writerow([t,l,p,c,split,d,a,b,idx[a][t],idx[b][t]])
(out/'input-sha256.txt').write_text(''.join(f'{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n' for f in sorted(inputs.iterdir()) if f.is_file()))
(out/'excluded-tics.txt').write_text('\n'.join(map(str,sorted(excluded)))+'\n')
print('frozen selected',len(chosen), 'previous exclusions',len(excluded),flush=True)
print((out/'selection.tsv').read_text(),flush=True)
