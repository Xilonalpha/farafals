"""Diagnostic only. Published shadow geometry, same S29 data. No model selection or FAP."""
import csv
from pathlib import Path
import runpy
import sys
import numpy as np
import astropy
import celerite2

here = Path(__file__).resolve().parent
ref = runpy.run_path(str(here / 'replay-celerite2-shadow.py'))
if celerite2.__version__ != '0.3.2':
    raise ValueError('Use celerite2 0.3.2')
print('numpy', np.__version__, 'astropy', astropy.__version__, 'celerite2', celerite2.__version__)
ref['verify']()
with (here / 'kotlin-coherent-control-results.tsv').open() as f:
    record, = (r for r in csv.DictReader(f, delimiter='\t')
               if r['TIC'] == '100100827' and r['discovery_arm'] == 'RAW_PDCSAP')
with (here / 'kotlin-coherent-control-products.tsv').open() as f:
    files = {r['role']:r for r in csv.DictReader(f, delimiter='\t') if r['tic'] == '100100827'}
orbits = [tuple(float(record[m+'_'+k]) for k in ('period_days','epoch_BTJD','duration_days'))
          for m in ('seed','shadow')]
sets = []
for role in ('DISCOVERY_1','DISCOVERY_2'):
    t,y,e = ref['get'](Path(sys.argv[1]),files[role])
    mask = ref['keep_out'](t,orbits,(0.,))
    sets.append(ref['normalize'](t[mask],y[mask],e[mask],np.ones(mask.sum(), bool)))
kernels = ref['choose'](sets)
if kernels != [(0.,.02,100.),(400.,.32,0.)]:
    raise ValueError('Training mismatch')
t,y,e = ref['get'](Path(sys.argv[1]),files['HOLDOUT'])
t,y,e = ref['normalize'](t,y,e,ref['keep_out'](t,orbits,ref['PHASES']))
p,epoch,d = orbits[1]
def template(minutes):
    return -ref['profile'](t,p,epoch+minutes/1440,d,0.)
# Fixed design. Project a shifted synthetic response onto the original template,
# then separately shift the fitting template on the unchanged real light curve.
print('arm offset_min transfer_fraction real_depth_ppm conditional_sd_ppm')
for kernel,expected in zip(kernels,(6537.97133,85.49482)):
    cov = ref['Covariance'](t,e,kernel)
    x = ref['design'](t)
    z = ref['residual'](cov,x,y)
    def weight(v):
        u = ref['residual'](cov,x,v)
        w = cov.inverse(u)
        h = u@w
        return w/h, h**-.5
    w0,_ = weight(template(0))
    for minutes in (-30,-20,-10,-5,0,5,10,20,30):
        model = template(minutes)
        transfer = w0@model
        w,sd = weight(model)
        depth = w@z
        if minutes == 0:
            np.testing.assert_allclose([transfer,depth],[1.,expected],atol=1.e-4,rtol=0.)
        print('white' if not kernel[0] else 'SHO',minutes,f'{transfer:.6f} {depth:.4f} {sd:.4f}')

# Compare an external timing prediction, retaining duration, shape, masks and kernels.
import json
import hashlib
raw = (here / 'wasp18-ps-cortes-zuleta.json').read_bytes()
if hashlib.sha256(raw).hexdigest() != '157572c226bdb99444eccce9b8087f9c039378ee44cac411c516d2bf11732641':
    raise ValueError('NASA ps record changed')
planet, = json.loads(raw)
if planet['pl_name'] != 'WASP-18 b' or planet['pl_tsystemref'] != 'BJD-TDB':
    raise ValueError('Unverified ephemeris')
q = planet['pl_orbper']
ref_epoch = planet['pl_tranmid'] - 2457000.
for at in [t.min(),t.max()]:
    center = ref_epoch + round((at-ref_epoch)/q)*q
    delta = center - (epoch + round((center-epoch)/p)*p)
    print(f'BTJD={center:.6f} archive_minus_shadow_minutes={delta*1440:.4f}')
for kernel in kernels:
    cov = ref['Covariance'](t,e,kernel)
    z = ref['residual'](cov,x,y)
    original = ref['residual'](cov,x,template(0))
    ow = cov.inverse(original)
    print('archive',kernel)
    for phase in ref['PHASES']:
        pr = -ref['profile'](t,q,ref_epoch,d,phase)
        u = ref['residual'](cov,x,pr)
        n = u@cov.inverse(u)
        print(f'phase={phase} depth_ppm={u@cov.inverse(z)/n:.4f} conditional_sd_ppm={n**-.5:.4f} '
              f'transfer_to_shadow={ow@pr/(ow@original):.6f}')
