"""Cross-check exact official FITS parser inputs; quality-mask comparison is descriptive only."""
import csv,hashlib
from pathlib import Path
import numpy as np
from astropy.utils import iers
iers.conf.auto_download=False
import lightkurve as lk
from lightkurve.utils import TessQualityFlags
p=Path(__file__).parent
assert lk.__version__=='2.6.0'
print('case\tside\tquality_zero_kotlin\tquality_zero_lightkurve\tdefault_finite_rows\textra_default\tmax_time_seconds\tmax_flux_delta\tmax_flux_err_delta')
alln=0
for r in csv.DictReader((p/'all-inputs.tsv').open(),delimiter='\t'):
 for side in ('A','B'):
  f=Path(r['file'+side]); assert hashlib.sha256(f.read_bytes()).hexdigest()==r['sha'+side]
  k=np.loadtxt(p/'cadences'/f"{r['name']}-{side}.tsv")
  # Public reader; override default bitmask only to compare identical quality policy.
  all_lc=lk.read(f,flux_column='pdcsap_flux',quality_bitmask='none')
  quality=np.asarray(all_lc.quality,dtype=np.int64)
  time=np.asarray(all_lc.time.btjd,dtype=float); flux=np.asarray(all_lc.flux.value,dtype=float); err=np.asarray(all_lc.flux_err.value,dtype=float)
  cad=np.asarray(all_lc.cadenceno,dtype=np.int64)
  finite=np.isfinite(time)&np.isfinite(flux)
  strict=finite&(quality==0)
  default=finite&TessQualityFlags.create_quality_mask(quality,bitmask='default')
  ref=np.column_stack([cad[strict],time[strict],flux[strict],err[strict]])
  assert np.all(np.isfinite(ref)) and np.all(ref[:,3]>0)
  assert len(ref)==len(k),(r['name'],side,len(ref),len(k))
  assert np.array_equal(ref[:,0],k[:,0]),'cadence identity'
  time_delta=np.max(abs(ref[:,1]-k[:,1]))*86400
  flux_delta=np.max(abs(ref[:,2]-k[:,2])); err_delta=np.max(abs(ref[:,3]-k[:,3]))
  assert time_delta<1e-4 and flux_delta==0 and err_delta==0
  alln+=len(k)
  print(r['name'],side,len(k),len(ref),np.sum(default),np.sum(default&~strict),time_delta,flux_delta,err_delta,sep='\t')
print("total",alln,sep="\t")
