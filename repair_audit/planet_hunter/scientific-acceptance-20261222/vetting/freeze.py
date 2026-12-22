import csv,pathlib
base=pathlib.Path("repo/repair_audit/planet_hunter")
def read(path):return {r['tic']:r for r in csv.DictReader(open(base/path),delimiter='\t')}
def gates(path):return {r['tic']:r for r in csv.DictReader(open(base/path),delimiter='\t') if r['band']=='STANDARD' and r['searchTrend']=='ORIGINAL'}
cohort=read('secondary-physics-20261222/cohort/manifest.tsv')
reg=read('secondary-physics-20261222/cohort/regression-manifest.tsv')
cases=[
('424865156','PLANET_HAT_P_7',reg,read('secondary-physics-20261222/production-regression.tsv')),
('229510866','PLANET_TOI1181',cohort,read('secondary-physics-20261222/production-secondary.tsv')),
('178284729','EB_NUMERIC_PASS',reg,read('secondary-physics-20261222/production-regression.tsv')),
('362259855','EB_SECONDARY_VETO',cohort,read('secondary-physics-20261222/production-secondary.tsv')),
('229751802','EB_HARMONIC_VETO',read('third-paired/manifest.tsv'),gates('third-paired/run-gates.tsv')),
('233120979','EB_NUMERIC_PASS',read('third-paired/holdout/manifest.tsv'),gates('third-paired/holdout/run-gates.tsv')),
]
with open('frozen-tpf.tsv','w') as f:
 w=csv.writer(f,delimiter='\t');w.writerow(['tic','label','side','sector','filename','period','epoch','durationHours'])
 for tic,label,meta,g in cases:
  for side in ['A','B']:
   m=meta[tic];r=g[tic]
   w.writerow([tic,label,side,m['sector'+side],m['file'+side].replace('_lc.fits','_tp.fits'),r.get('P',r.get('period')),r.get('T0',r.get('epoch')),r.get('Dhours',r.get('durationHours'))])
