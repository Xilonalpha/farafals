import csv,hashlib
from pathlib import Path
import numpy as np
from astropy.utils import iers
iers.conf.auto_download=False
import lightkurve as lk
p=Path(__file__).parent
out=p/'flattened';out.mkdir(exist_ok=True)
assert lk.__version__=='2.6.0'
for r in csv.DictReader((p/'all-inputs.tsv').open(),delimiter='\t'):
 for side in ('A','B'):
  f=Path(r['file'+side]);assert hashlib.sha256(f.read_bytes()).hexdigest()==r['sha'+side]
  lc=lk.read(f,flux_column='pdcsap_flux',quality_bitmask='none')
  v=(np.asarray(lc.quality)==0)&np.isfinite(lc.time.btjd)&np.isfinite(lc.flux.value)
  lc=lc[v];raw=np.asarray(lc.flux.value,dtype=float);t=np.asarray(lc.time.btjd,dtype=float)
  flat,trend=lc.flatten(window_length=721,polyorder=2,break_tolerance=5,niters=3,sigma=3,return_trend=True)
  ft=np.asarray(flat.time.btjd,dtype=float);fv=np.asarray(flat.flux.value,dtype=float);fe=np.asarray(flat.flux_err.value,dtype=float);tr=np.asarray(trend.flux.value,dtype=float)
  assert np.array_equal(t,ft) and np.all(np.isfinite(fv)) and np.all(np.isfinite(fe)&(fe>0)) and np.all(np.isfinite(tr)&(tr>0))
  np.savetxt(out/f"{r['name']}-{side}.tsv",np.column_stack([t,raw,fv-1,fe]),delimiter='\t',fmt='%.17g')
  print(r['name'],side,len(t),float(np.min(tr)),float(np.max(tr)),flush=True,sep='\t')
