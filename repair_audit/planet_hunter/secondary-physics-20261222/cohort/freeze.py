import csv,json,re,hashlib,sys
from pathlib import Path
p=Path(__file__).parent
repo=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else p.parents[3]
pdir=repo/'repair_audit/planet_hunter'
excluded=set()
for f in [pdir/'final-sensitivity/panel.tsv',pdir/'final-sensitivity/independent/paired-manifest.tsv',pdir/'cross-trend-review-20261222/selection.tsv',pdir/'cross-trend-review-20261222/old-controls.tsv',pdir/'individual-noise-20261222/cohort/selection.tsv']:
 for r in csv.DictReader(f.open(),delimiter='\t'):
  try:excluded.add(int(r['tic']))
  except:pass
idx={}
for s in range(1,27):
 idx[s]={int(n.split('-')[2]):n for n in re.findall(r'tess\d+-s\d{4}-\d{16}-\d{4}-s_lc\.fits',(p/'inputs'/f'sector{s}.sh').read_text())}
def pair(t):
 for s in range(1,26):
  if t in idx[s] and t in idx[s+1]:return (s,s+1)
ebs={int(x['tess_id']):x for x in csv.DictReader((p/'inputs/eb.csv').open()) if x['period'] and .6<=float(x['period'])<8}
allp={int(r['tic_id'].split()[-1]) for r in json.loads((p/'inputs/all-planet-tic.json').read_text()) if str(r['tic_id']).split()[-1].isdigit()}
# Study population only. Radius, temperature and period not supplied to blind search.
ps={}
for r in json.loads((p/'inputs/nasa.json').read_text()):
 try:t=int(r['tic_id'].split()[-1])
 except:continue
 if t in excluded or t in ebs or not pair(t):continue
 if .6<=r['pl_orbper']<8 and r['pl_rade']>=8 and r['pl_eqt']>=1500:
  ps.setdefault(t,[]).append(r)
def rank(t):return hashlib.sha256(f'SINTESYS-DV-SECONDARY-20261222:{t}'.encode()).hexdigest()
chosen=[]
for t in sorted(ps,key=rank)[:8]:
 r=sorted(ps[t],key=lambda q:q['pl_name'])[0];chosen.append((t,r['pl_name'],'HOT_GIANT',r['pl_orbper'],r['pl_trandep']*10000,*pair(t)))
for label,eligible in [('EB_DETACHED',lambda r:float(r['morph_coeff'])<.5),('EB_OTHER',lambda r:float(r['morph_coeff'])>=.5)]:
 cand=[t for t,r in ebs.items() if t not in excluded and t not in allp and pair(t) and r['morph_coeff'] and eligible(r)]
 for t in sorted(cand,key=rank)[:4]:
  chosen.append((t,f'EB TIC {t}',label,float(ebs[t]['period']),None,*pair(t)))
with (p/'selection.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','label','stratum','referencePeriod','referenceDepthPpm','sectorA','sectorB','fileA','fileB'])
 for t,l,c,per,dep,a,b in chosen:w.writerow([t,l,c,per,dep,a,b,idx[a][t],idx[b][t]])
print('hot eligible',len(ps),'selected',len(chosen))
