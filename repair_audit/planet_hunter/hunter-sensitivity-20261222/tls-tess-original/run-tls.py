"""Frozen TLS 2.0 reference on unchanged Kotlin-prepared A data only."""
import os,sys,pathlib,csv,hashlib,time,importlib.metadata as md
for k in ('OPENBLAS_NUM_THREADS','OMP_NUM_THREADS','MKL_NUM_THREADS','NUMBA_NUM_THREADS'): os.environ[k]='1'
import numpy as np
from transitleastsquares import transitleastsquares,period_grid
root=pathlib.Path(sys.argv[1])
assert md.version('transitleastsquares')=='2.0'
with (root/'bounds.tsv').open() as f: rows=[l.split('\t') for l in f.read().splitlines()]
only=sys.argv[2] if len(sys.argv)>2 else None
for tic,na,nb,lo,hi,grid in rows:
 if only and tic!=only: continue
 p=root/'A'/f'{tic}.tsv'; t,y,e=np.loadtxt(p).T
 assert len(t)==int(na) and np.all(np.diff(t)>0) and np.all(e>0) and np.all(1+y>0)
 settings=dict(R_star=1.0,M_star=1.0,time_span=t[-1]-t[0],period_min=float(lo),period_max=float(hi),n_transits_min=3,oversampling_factor=3)
 pg=period_grid(**settings)
 opts={k:v for k,v in settings.items() if k!='time_span'}
 start=time.monotonic()
 f=transitleastsquares(t,1+y,e).power(**opts,backend='fused',transit_template='default',duration_grid_step=1.1,use_threads=1,show_progress_bar=False,verbose=False)
 ps=np.array(f.periods,dtype=float)
 assert np.array_equal(np.sort(ps),np.sort(pg))
 v=[tic,'TLS_FUSED_FULL',f.period,f.T0,f.duration,1-f.depth,f.SDE,len(ps),min(ps),max(ps),len(t),time.monotonic()-start,hashlib.sha256(p.read_bytes()).hexdigest()]
 print('RECEIPT\t'+'\t'.join(map(str,v)),flush=True)
