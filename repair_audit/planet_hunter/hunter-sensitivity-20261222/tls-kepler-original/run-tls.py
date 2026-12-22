import os,sys,pathlib,csv,hashlib,time,importlib.metadata as md
for k in ('OPENBLAS_NUM_THREADS','OMP_NUM_THREADS','MKL_NUM_THREADS','NUMBA_NUM_THREADS'): os.environ[k]='1'
import numpy as np
from transitleastsquares import transitleastsquares,period_grid
assert md.version('transitleastsquares')=='2.0'
priors={r['kic']:r for r in csv.DictReader(open('stellar-priors.tsv'),delimiter='\t')}
rows=[l.split('\t') for l in open('A-cadences.tsv').read().splitlines()]
only=sys.argv[1]
for kic,na,tmin,tmax,sha in rows:
 if kic!=only:continue
 p=pathlib.Path('A')/f'{kic}.tsv';assert hashlib.sha256(p.read_bytes()).hexdigest()==sha
 t,y,e=np.loadtxt(p).T
 assert len(t)==int(na) and np.all(np.diff(t)>0) and np.all(e>0) and np.all(1+y>0)
 offset=t[0]-1; u=t-offset; s=priors[kic]
 settings=dict(R_star=float(s['Rsol']),M_star=float(s['Msol_inferred']),time_span=t[-1]-t[0],period_min=.6,period_max=(t[-1]-t[0])/2,n_transits_min=3,oversampling_factor=3)
 pg=period_grid(**settings)
 print('GRID\t'+ '\t'.join(map(str,[kic,len(pg),min(pg),max(pg),settings['period_min'],settings['period_max'],s['Rsol'],s['Msol_inferred']])),flush=True)
 opts={k:v for k,v in settings.items() if k!='time_span'}
 opts.update(M_star_min=min(.1,settings['M_star']),M_star_max=max(1.,settings['M_star']),R_star_min=min(.13,settings['R_star']),R_star_max=max(3.5,settings['R_star']))
 start=time.monotonic()
 f=transitleastsquares(u,1+y,e).power(**opts,backend='fused',transit_template='default',duration_grid_step=1.1,use_threads=1,show_progress_bar=False,verbose=False)
 ps=np.array(f.periods,dtype=float);assert np.array_equal(np.sort(ps),np.sort(pg))
 v=[kic,'TLS_FUSED_FULL',f.period,f.T0+offset,f.duration*24,(1-f.depth)*1e6,f.SDE,len(ps),min(ps),max(ps),len(t),time.monotonic()-start,sha,offset]
 print('RECEIPT\t'+'\t'.join(map(str,v)),flush=True)
