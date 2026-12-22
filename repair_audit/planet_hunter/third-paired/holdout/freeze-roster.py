import csv,json,re,hashlib,sys
from pathlib import Path
p=Path(__file__).parent
repo=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else p.parents[3]
excluded={int(r['tic']) for f in [repo/'repair_audit/planet_hunter/final-sensitivity/panel.tsv',repo/'repair_audit/planet_hunter/final-sensitivity/independent/paired-manifest.tsv'] for r in csv.DictReader(f.open(),delimiter='\t')}
idx={}
for s in range(1,27):
 x=(p/'inputs'/f'sector{s}.sh').read_text();idx[s]={int(name.split('-')[2]):name for name in re.findall(r'tess\d+-s\d{4}-\d{16}-\d{4}-s_lc\.fits',x)}
def pair(tic):
 for s in range(1,26):
  if tic in idx[s] and tic in idx[s+1]:return (s,s+1)
ebs={int(x['tess_id']):x for x in csv.DictReader((p/'inputs/eb.csv').open()) if x['period'] and float(x['period'])>=.2 and float(x['period'])<8}
all_planets={int(r['tic_id'].split()[-1]) for r in json.loads((p/'inputs/all-planet-tic.json').read_text()) if str(r['tic_id']).split()[-1].isdigit()}
# Also exclude all prior explicitly pinned numerical review cases, including cross-label records.
excluded.update({100100827,260128333,110996418,231717326})
excluded.update(int(r['tic']) for r in csv.DictReader((repo/'repair_audit/planet_hunter/cross-trend-review-20261222/selection.tsv').open(),delimiter='\t'));seen=set(excluded);chosen=[]
excluded.update(int(r['tic']) for r in csv.DictReader((repo/'repair_audit/planet_hunter/individual-noise-20261222/cohort/selection.tsv').open(),delimiter='\t'))
seen=set(excluded)
excluded.update(int(r['tic']) for r in csv.DictReader((repo/'repair_audit/planet_hunter/third-paired/selection.tsv').open(),delimiter='\t'))
seen=set(excluded)
def rank(tic):return hashlib.sha256(f'SINTESYS-20261222-INDEPENDENT-FOURTH-A-B:{tic}'.encode()).hexdigest()
cats={}
for r in json.loads((p/'inputs/nasa.json').read_text()):
 try:t=int(r['tic_id'].split()[-1])
 except:continue
 if t in excluded or t in ebs or not pair(t):continue
 cats.setdefault(t,[]).append(r)
spec=[('SHORT',lambda r:r['pl_orbper']<.6),('WEAK',lambda r:r['pl_trandep']*10000<100),('STANDARD',lambda r:r['pl_orbper']>=.6 and r['pl_trandep']*10000>=100)]
for category,eligible in spec:
 cand=[(t,sorted([r for r in rs if eligible(r)],key=lambda r:r['pl_name'])) for t,rs in cats.items() if t not in seen]
 cand=[(t,rs[0]) for t,rs in cand if rs]
 print(category,len(cand))
 for tic,r in sorted(cand,key=lambda q:rank(q[0]))[:3]:
  seen.add(tic);chosen.append((tic,r['pl_name'],category,r['pl_orbper'],r['pl_trandep']*10000,*pair(tic)))
# split binaries by catalog morphology, not actual data.
for category,eligible in [('EB_DETACHED',lambda r:r['morph_coeff'] and float(r['morph_coeff'])<.5),('EB_OTHER',lambda r:r['morph_coeff'] and float(r['morph_coeff'])>=.5)]:
 cand=[t for t,r in ebs.items() if t not in seen and t not in all_planets and pair(t) and eligible(r)]
 print(category,len(cand))
 for tic in sorted(cand,key=rank)[:3]:
  r=ebs[tic];seen.add(tic);chosen.append((tic,'EB TIC '+str(tic),category,float(r['period']),None,*pair(tic)))
with (p/'selection.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','label','stratum','referencePeriod','referenceDepthPpm','sectorA','sectorB','fileA','fileB'])
 for t,l,c,per,dep,a,b in chosen:w.writerow([t,l,c,per,dep,a,b,idx[a][t],idx[b][t]])
print('selected',len(chosen))
