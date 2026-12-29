"""Profile a bounded set of fixed PRF source hypotheses on a real difference image.
Not a calibrated statistical test. All pixels including negative flux are used.
"""
import hashlib, json, math, sys
from pathlib import Path
from xml.etree import ElementTree as ET
import numpy as np
p=Path(sys.argv[1]).resolve(); d=p/'tic-photometry/prf97'; H=lambda b:hashlib.sha256(b).hexdigest()
prior=d/'audit_conditional_prf.py'
assert H(prior.read_bytes())=='a30ddd01e4a1469ac3a2bda88923c01a1bd6d955d15bfbe052b6b0cbe4b6d47a'
# Reuse pinned original model/geometry loading verbatim; omit its previous fit/print.
code=prior.read_text()
prefix=code.split('required=bud[',1)[0]
assert len(prefix)<len(code)
scope={}
exec(compile(prefix,str(prior),'exec'),scope)
env=scope['env']; models=scope['models']; pos=scope['pos']
xml=p/'dvr-metadata/tess2025258033922-s0097-s0097-0000000231717326-01067_dvr.xml'
assert H(xml.read_bytes())=='baa9eddefcfe56a88582a4463c2917ffa455d1751b1c7d145a785f0022b38646'
r=ET.fromstring(xml.read_bytes()); n={'d':'http://www.nasa.gov/2018/TESS/DV'}
assert r.get('ticId')=='231717326' and r.get('simData')=='false'
e=r.find('d:planetResults',n); assert e.get('planetNumber')=='1'
di=e.find('d:differenceImageResults',n); assert di.get('sector')=='97' and di.get('numberOfTransits')=='15'
pixels=[]
for x in di.findall('d:differenceImagePixelData',n):
 a=x.find('d:meanFluxDifference',n);pixels.append((int(x.get('ccdColumn')),int(x.get('ccdRow')),float(a.get('value')),float(a.get('uncertainty'))))
pixels.sort();assert len(pixels)==121 and len({(a,b) for a,b,_,_ in pixels})==121
xx,yy,y,s=np.array(pixels,dtype=float).T
assert np.isfinite(y).all() and np.isfinite(s).all() and (s>0).all()
xx=xx.astype(int);yy=yy.astype(int);w=1./s**2
def fit(t,idx,bg):
 a=t[idx]; z=y[idx]; W=w[idx]
 if bg:
  sw=math.fsum(W); ma=math.fsum(W*a)/sw; mz=math.fsum(W*z)/sw
  ac=a-ma; zc=z-mz
 else: ac=a; zc=z; ma=mz=0.
 f=max(0.,math.fsum(W*ac*zc)/math.fsum(W*ac**2))
 b=mz-f*ma if bg else 0.
 loss=math.fsum(W*(z-f*a-b)**2)
 # Independent weighted least squares oracle with constrained boundary.
 X=np.column_stack((a,np.ones(len(a)))) if bg else a[:,None]
 c=np.linalg.lstsq(X*np.sqrt(W[:,None]),z*np.sqrt(W),rcond=None)[0]
 if c[0]<0: c=np.array([0.,math.fsum(W*z)/math.fsum(W)]) if bg else np.array([0.])
 other=float(np.sum(W*(z-X@c)**2))
 assert math.isclose(loss,other,rel_tol=1e-10,abs_tol=1e-8),(loss,other)
 return (loss,f,b)
indices=np.arange(len(y)); subs=[indices]+[np.delete(indices,i) for i in indices]
out=[]
for shift in (0,44):
 templates={}
 for label,key in [('target','conditional_target_raw_pixel'),('neighbour','conditional_neighbor_raw_pixel')]:
  x,z=pos[key];x+=shift
  models_at,_,refs=env.field_planes(4,1,x,z,models)
  cen=[(cx,cy) for cx in env.centers(x) for cy in env.centers(z)]
  assert len(cen)==1
  cx,cy=cen[0];xi=xx+shift-cx+6;yi=yy-cy+6
  assert np.all((xi>=0)&(xi<13)&(yi>=0)&(yi<13))
  vals=[]
  for k,plane in enumerate(models_at):
   total=math.fsum(plane.ravel());assert total>0 and math.isfinite(total)
   t=plane[yi,xi]/total;assert np.any(t>0)
   vals.append(t)
  assert len(vals)==81
  templates[label]=vals
 for bg in (False,True):
  rows=[]
  for idx in subs:
   source={}
   for label,ts in templates.items():
    fits=[fit(t,idx,bg) for t in ts]
    best=min(range(81),key=lambda j:(fits[j][0],j))
    source[label]={'best_phase_ordinal':best,'min_diagonal_weighted_residual':fits[best][0], 'amplitude_finite_stamp':fits[best][1],'constant_background':fits[best][2], 'phase_losses':[v[0] for v in fits]}
   delta=source['neighbour']['min_diagonal_weighted_residual']-source['target']['min_diagonal_weighted_residual']
   rows.append({'removed_pixel':None if len(idx)==121 else list(map(int,(xx[np.setdiff1d(indices,idx)[0]],yy[np.setdiff1d(indices,idx)[0]]))), 'sources':source,'delta_neighbour_minus_target':delta})
  jack=[a['delta_neighbour_minus_target'] for a in rows[1:]]
  out.append({'RAWX_offset':shift,'background_fitted':bg,'all_pixels_delta':rows[0]['delta_neighbour_minus_target'],'leave_one_pixel_range':[min(jack),max(jack)],'leave_one_pixel_target_preferred_count':sum(a>0 for a in jack),'leave_one_pixel_total':len(jack),'profiles':rows})
plan=d/'shape-fit/PLAN.json'
print(json.dumps({'scope':'CONDITIONAL_DIAGONAL_SHAPE_COMPARISON_NOT_CALIBRATED','plan_sha256':H(plan.read_bytes()),'source_sha256':H(prior.read_bytes()),'xml_sha256':H(xml.read_bytes()),'n_pixels':len(y),'variants':out,'FAP':None,'FPP':None,'NFPP':None,'source_exclusion':False,'protected_access':False},sort_keys=True,allow_nan=False,separators=(',',':')))
