"""Independent ESA DR4 spectroscopy diagnostic; no planet/EB promotion."""
import csv,sys,pathlib,math,json
import numpy as np
from astropy.time import Time
p=pathlib.Path(sys.argv[1])
r=list(csv.DictReader(p.open()))
assert len(set(x['transit_id'] for x in r))==len(r)
assert {x['source_id'] for x in r}=={'5094154336332482176'}
v=[q for q in r if q['rv_validity_flag']=='true' and q['radial_velocity'] not in ['','NaN'] and float(q['radial_velocity_error'])>0]
t=Time(np.array([float(q['obs_time_rv']) for q in v]),2455197.5,format='jd',scale='tcb').tdb.jd-2457000
y=np.array([float(q['radial_velocity']) for q in v]); e=np.array([float(q['radial_velocity_error']) for q in v])
assert np.isfinite(t).all() and np.isfinite(y).all() and np.isfinite(e).all()
# Frozen original A blind box. No ephemeris from EB catalogue, no tuning on RV.
p_a=2.2354928230661564;t0=1412.7010952811065
phi=2*np.pi*(t-t0)/p_a
fits={}
for label,X in [('constant',np.ones((len(v),1))),('fixed_transit_phase',np.array([np.ones(len(v)),np.sin(phi)]).T),('fixed_period_free_phase',np.array([np.ones(len(v)),np.sin(phi),np.cos(phi)]).T)]:
 W=X/e[:,None];c=np.linalg.lstsq(W,y/e,rcond=None)[0];C=np.linalg.inv(W.T@W);chi=((y-X@c)/e)@((y-X@c)/e)
 fits[label]={'coefficients_km_s':c.tolist(),'conditional_errors_km_s':np.sqrt(np.diag(C)).tolist(),'chi2':float(chi),'dof':len(y)-len(c),'amplitude_km_s':float(np.hypot(*c[1:])) if len(c)==3 else None}
print(json.dumps({'source_id':'5094154336332482176','n_original':len(r),'n_valid':len(v),'BTJD_span':[float(t.min()),float(t.max())],'rv_minmax':[float(y.min()),float(y.max())],'error_minmax':[float(e.min()),float(e.max())],'period_days_fixed':p_a,'epoch_btjd_fixed':t0,'fits':fits,'scope':'conditional weighted circular diagnostic; correlated errors, period uncertainty and eccentricity not modelled; not association or FAP'},indent=2))
