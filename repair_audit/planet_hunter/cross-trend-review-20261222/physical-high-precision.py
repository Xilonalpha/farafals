"""Independent 70-digit disk-integral oracle for a central uniform-disk transit."""
import csv,mpmath as mp
from pathlib import Path
mp.mp.dps=70
p=Path(__file__).parent
rows=list(csv.DictReader((p/'physical.tsv').open(),delimiter='\t'));groups={}
for r in rows:groups.setdefault((r['period'],r['durationDays'],r['depth']),[]).append(r)
print('period\tdurationDays\tdepth\trows\tmax_flux_ppm_delta_high_precision')
for (P,D,depth),rs in groups.items():
 per,d,dep=map(mp.mpf,(P,D,depth));k=mp.sqrt(dep);a=(1+k)/mp.sin(mp.pi*d/per)
 def occult(t):
  z=a*abs(mp.sin(2*mp.pi*t/per))
  if z>=1+k:return mp.mpf(0)
  if z<=1-k:return mp.mpf(1)
  # Independent integral of circular segment heights (equivalent area,
  # different numerical expression from the Kotlin Heron form).
  x=(z*z+1-k*k)/(2*z)
  H=lambda rad,u:rad*rad*mp.acos(u/rad)-u*mp.sqrt(max(mp.mpf(0),rad*rad-u*u))
  return (H(mp.mpf(1),x)+H(k,z-x))/(mp.pi*k*k)
 errors=[]
 for r in rs:
  t=mp.mpf(r['phase']);v=mp.fsum(occult(t+mp.mpf(120)/86400*(mp.mpf(j)/10-mp.mpf('.5'))) for j in range(11))/11
  errors.append(abs(v-mp.mpf(r['profile']))*dep*1e6)
 error=max(errors);print(P,D,depth,len(rs),mp.nstr(error,12),sep='\t')
 assert error < mp.mpf('1e-5')
