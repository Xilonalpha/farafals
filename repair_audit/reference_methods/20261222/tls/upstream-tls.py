#!/usr/bin/env python3
"""Unmodified TLS on the exact native grouped-trend A inputs; no B flux path."""
from contextlib import redirect_stdout,redirect_stderr
from importlib.metadata import version
import csv,io,os,sys
from pathlib import Path
for name in ("OPENBLAS_NUM_THREADS","OMP_NUM_THREADS","MKL_NUM_THREADS","NUMBA_NUM_THREADS"):
 os.environ[name]="1"
os.environ.setdefault("NUMBA_CACHE_DIR",str(Path(__file__).parent.resolve()/"numba-cache"))
import numpy as np
from transitleastsquares import transitleastsquares,period_grid
if version('transitleastsquares')!='2.0': raise RuntimeError('TLS 2.0 required')
here=Path(__file__).resolve().parent
raw=Path(sys.argv[1])
w=csv.writer(sys.stdout,delimiter='\t',lineterminator='\n')
w.writerow("target arm status a_end a_count period epoch duration depth sde grid_count grid_low grid_high".split())
for r in csv.DictReader(open(here/'stellar-priors.tsv'),delimiter='\t'):
 name=r['target']; v=np.genfromtxt(raw/(name+'.tsv'),delimiter='\t',names=True); t,y,err=[v[key] for key in ('btjd','flux','err')]
 assert np.all(np.diff(t)>0) and np.all(err>0) and np.all(np.isfinite(y))
 for arm,mass,radius in [('UPSTREAM_SOLAR',1.,1.),('UPSTREAM_STELLAR',float(r['mass_solar']),float(r['radius_solar']))]:
  k=dict(period_min=float(r['lo_d']),period_max=float(r['hi_d']),M_star=mass,R_star=radius,oversampling_factor=3,n_transits_min=3)
  with redirect_stdout(io.StringIO()),redirect_stderr(io.StringIO()):
   try:pg=period_grid(time_span=t[-1]-t[0],**k)
   except ValueError as ex:
    if 'Empty period grid.' not in str(ex): raise
    pg=[]
   if not len(pg):result=None; status='EMPTY_UPSTREAM_GRID'
   elif len(pg)*len(t)>500_000_000:result=None;status='UNSEARCHED_RESOURCE_ENVELOPE'
   else:
    result=transitleastsquares(t,y,err).power(**k,transit_template='default',
      duration_grid_step=1.1,use_threads=1,show_progress_bar=False,verbose=False)
    status='OK' if k['period_min']<=result.period<=k['period_max'] else 'NO_IN_DOMAIN_PERIOD'
  g=pg if result is None else result.periods
  values=[None]*5 if result is None else [result.period,result.T0,result.duration,1-result.depth,result.SDE]
  w.writerow([name,arm,status,t[-1],len(t),*values,len(g),min(g) if len(g) else None,max(g) if len(g) else None])
  sys.stdout.flush()
# Audit upstream geometry only for the documented TOI-561 prior. This is not a flux replay.
p=0.446578
for label,mass,radius in [('SOLAR',1.,1.),('WEISS',.805,.832)]:
 try:
  with redirect_stdout(io.StringIO()),redirect_stderr(io.StringIO()):
   pg=period_grid(R_star=radius,M_star=mass,time_span=55.,period_min=.30,period_max=.60,oversampling_factor=3,n_transits_min=3)
 except ValueError as ex:
  if 'Empty period grid.' not in str(ex): raise
  pg=[]
 print(f'TOI561_{label}_GRID_MIN={min(pg) if len(pg) else "NA"}_CATALOG_PERIOD_IN_DOMAIN={bool(len(pg) and min(pg)<=p<=max(pg))}',file=sys.stderr)
