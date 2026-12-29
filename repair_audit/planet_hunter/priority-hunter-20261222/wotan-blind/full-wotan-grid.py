import os,sys,pathlib,time,csv,hashlib,concurrent.futures
import numpy as np
import astropy
from astropy.timeseries import BoxLeastSquares
assert astropy.__version__=='8.0.3'
root=pathlib.Path(sys.argv[1]); dur=np.array([20,40,80,160,320],float)/1440
def run(r):
 tic=r['tic']; wait=time.monotonic()+240
 while True:
  found=[x.split('\t') for x in (root/'kotlin.tsv').read_text().splitlines() if x.startswith(tic+'\t')]
  if found:break
  if time.monotonic()>wait:return tic, None, 'A_PREP_UNAVAILABLE'
  time.sleep(1)
 a=found[0]; n=int(a[1]); t,y,e=np.loadtxt(root/(tic+'.tsv')).T
 assert len(t)==n
 model=BoxLeastSquares(t,y,e)
 pgrid=np.asarray(model.autoperiod(dur,minimum_period=float(r['minimum']),maximum_period=float(r['maximum']),frequency_factor=1),dtype='<f8')
 sha=hashlib.sha256(pgrid.tobytes()).hexdigest(); estimate=len(t)*len(pgrid)
 if estimate>5_000_000_000:return tic,None,f'BUDGET_{estimate}'
 best=None;start=time.monotonic()
 for i in range(0,len(pgrid),4096):
  res=model.power(pgrid[i:i+4096],dur,objective='likelihood',method='fast',oversample=10)
  j=int(np.argmax(res.log_likelihood));cur=[float(x[j]) for x in (res.period,res.transit_time,res.duration,res.depth,res.depth_err,res.log_likelihood,res.depth_snr)]
  if best is None or cur[5]>best[5]:best=cur
 return tic,best,(len(t),len(pgrid),estimate,sha,time.monotonic()-start)
if __name__=='__main__':
 rows=list(csv.DictReader((root/'manifest.tsv').open(),delimiter='\t'))
 with concurrent.futures.ProcessPoolExecutor(max_workers=3) as pool, (root/'astropy-nominees.tsv').open('w',buffering=1) as f, (root/'astropy-grid.tsv').open('w',buffering=1) as g:
  w=csv.writer(f,delimiter='\t',lineterminator='\n'); w.writerow('tic method period epoch duration_days depth error likelihood snr'.split())
  for tic,best,info in pool.map(run,rows):
   print(tic,info,flush=True)
   if best is not None:w.writerow([tic,'WOTAN_ASTROPY_FULL',*best])
   g.write(tic+'\t'+str(info)+'\n')
