import csv,sys,hashlib
from pathlib import Path
import numpy as np
from astropy.utils import iers
iers.conf.auto_download=False
import lightkurve as lk
p=Path(__file__).parent
manifest=Path(sys.argv[1]);out=Path(sys.argv[2])
print('tic\tside\trows\tmax_residual_delta_ppm\tmax_error_delta_ppm')
for r in csv.DictReader(manifest.open(),delimiter='\t'):
 for i,side in enumerate(('A','B')):
  f=p/'data'/r['file'+side];assert hashlib.sha256(f.read_bytes()).hexdigest()==r['sha'+side]
  output=out/f"{r['tic']}-{i}.tsv"
  if not output.exists():print(r['tic'],side,'UNAVAILABLE',sep='\t');continue
  k=np.loadtxt(output)
  lc=lk.read(f,flux_column='pdcsap_flux',quality_bitmask='none')
  v=(np.asarray(lc.quality)==0)&np.isfinite(lc.time.btjd)&np.isfinite(lc.flux.value)
  lc=lc[v];t=np.asarray(lc.time.btjd,dtype=float)
  # Explicit double precision reference, consistent with Kotlin scientific math.
  lc=lk.LightCurve(time=lc.time,flux=np.asarray(lc.flux.value,dtype=float),flux_err=np.asarray(lc.flux_err.value,dtype=float))
  flat=lc.flatten(window_length=721,polyorder=2,break_tolerance=5,niters=3,sigma=3)
  assert len(k)==len(flat) and np.array_equal(k[:,0],t)
  dif=1e6*np.max(abs(k[:,1]-(flat.flux.value-1)))
  err=1e6*np.max(abs(k[:,2]-flat.flux_err.value))
  print(r['tic'],side,len(k),dif,err,sep='\t',flush=True)
