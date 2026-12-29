import csv, io, math, sys
from pathlib import Path
import numpy as np
from scipy.integrate import trapezoid

# Four untouched Feinstein et al. NIRISS source files. Pass paths in exact order.
obs, reference, without_water, without_co2 = map(Path, sys.argv[1:5])
raw_obs=obs.read_text()
header='wave,wave_error,dppm,dppm_err,order,quality'
assert header in raw_obs
pts=list(csv.DictReader(line for line in raw_obs.splitlines() if not line.startswith('#')))
xker=np.arange(1000)-500
sigma=10/(2*np.sqrt(2*np.log(2)))
ker=np.exp(-0.5*(xker/sigma)**2)
ker/=ker.sum()
models=[]
for path in [reference, without_water, without_co2]:
 a=np.loadtxt(path)
 assert len(a)>1000 and a.shape[1]==2 and np.isfinite(a).all()
 # Authors' convolve_model, default R=300 (native log grid R=3000).
 y=np.convolve(a[:,1],ker,mode='same')
 x=a[:,0]
 assert (np.diff(x)<0).all() and (a[:,1]>0).all() and (a[:,1]<0.1).all()
 models.append((x[::-1], y[::-1]*1e6))
assert all(np.array_equal(models[0][0],x) for x,y in models)
print('wave_um,half_width_um,depth_ppm,depth_error_ppm,order,reference_ppm,no_h2o_ppm,no_co2_ppm')
keys=set()
for r in pts:
 if float(r['quality'])!=0: continue
 w,h,d,e,o=map(float,(r['wave'],r['wave_error'],r['dppm'],r['dppm_err'],r['order']))
 assert all(map(math.isfinite,(w,h,d,e,o))) and w>h>0 and d>0 and e>0 and o in (1,2)
 assert (o,w) not in keys
 keys.add((o,w))
 def average(x,y):
  lo,hi=w-h,w+h
  assert x[40]<lo<hi<x[-41], 'bin lies outside supported convolution interval' # >9 sigma
  xx=np.concatenate(([lo],x[(x>lo)&(x<hi)],[hi]))
  return float(trapezoid(np.interp(xx,x,y),xx)/(2*h))
 print(','.join(str(r[k]) for k in ['wave','wave_error','dppm','dppm_err'])+','+str(int(o))+','+','.join(f'{average(x,y):.8f}' for x,y in models))
