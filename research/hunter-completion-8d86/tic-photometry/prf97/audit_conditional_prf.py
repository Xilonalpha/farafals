"""Reuse exact original research functions on two already-examined public positions.
Finite PRF model response, never a calibrated physical exclusion or FPP."""
import ast,hashlib,json,math,re,sys,types
from pathlib import Path
from decimal import Decimal,InvalidOperation
from fractions import Fraction
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'tic-photometry/prf97'
sourcepins={'prf_gate.py':'ee007bc6c531e08d4eefcc652cbc2deca5150e67d09c3ab9a7538d88d0453d7e','integrity_gate.py':'79e0ec2c1e98fcc85b0a2110e639f74259202e80fd8c66b9d53626709fbe2398','prf_recover.py':'a2ae7e634944ca08f4719311df904ca074ee4ad8f54dc4c38bb9d8036fc28934','prf_envelope.py':'cf642f6f9894bb064a2ccd4e1db703cc33bdd298a1abd21541935c5064d88c11'}
def extract(file, funcs, assigns, extra=None):
 b=(d/file).read_bytes();assert H(b)==sourcepins[file],file; m=ast.parse(b.decode()); exact=[]
 for x in m.body:
  if isinstance(x,(ast.FunctionDef,ast.ClassDef)) and x.name in funcs:exact.append(x)
  if isinstance(x,ast.Assign) and len(x.targets)==1 and isinstance(x.targets[0],ast.Name) and x.targets[0].id in assigns:exact.append(x)
 assert len(exact)==len(funcs)+len(assigns)
 ns=dict(np=np,math=math,re=re,hashlib=hashlib,Path=Path,Decimal=Decimal,InvalidOperation=InvalidOperation,Fraction=Fraction)
 if extra:ns.update(extra)
 exec(compile(ast.Module(body=exact,type_ignores=[]),file,'exec'),ns)
 return types.SimpleNamespace(**ns)
raw=extract('integrity_gate.py',{'Gate','need','fold','sum32','read_exact','value','padded','checks'},{'BLOCK','MASK','CODES'})
prf=extract('prf_gate.py',{'Gate','need','sha','number','scan','declared_interval','validate_grid_header','phases','audit'},{'LIMIT','CODES','KEYS','PHYSICAL_KEYS'},{'raw':raw})
prior=extract('prf_recover.py',{'Gate','need','bracket','model_key'},{'ROWS','COLS'})
env=extract('prf_envelope.py',{'Gate','need','weights','field_planes','mask_index','centers','envelope'},set(),{'prior':prior})
pinfiles={'APERTURE_GEOMETRY.json':'d3d32281deefeba79a9136b459cf09d1664b4a857cda7e3b58d20ddfc19a4b4e','LC_CENTROID_RESULT.json':'16319d9495c70fc914a079c201c0e045eab4e95af89f6f0ee47c971743260937','tic-photometry/RESULT.json':'daac6054d95ccd9d66b3185408ffb396c6b4c09c5666015cd46d7229f471d407'}
for n,h in pinfiles.items():assert H((p/n).read_bytes())==h
models={}
nodes=[]
for row in (1,513):
 for col in (45,557):
  z=prior.model_key(4,1,row,col);f=d/z['filename'];prior_rec=json.loads((d/(f.name+'.receipt.json')).read_text());assert prior_rec['url']==z['url'] and prior_rec['sha256']==H(f.read_bytes()) and prior_rec['bytes']==f.stat().st_size
  a=prf.audit(f,z);assert a['sha256']==prior_rec['sha256'];models[f.name]=(a['model'],a['uncertainty'],a['sha256'])
  nodes.append({k:v for k,v in a.items() if k not in ('model','uncertainty')}|{'url':z['url'],'filename':f.name,'model_planes':81,'uncertainty_planes':81})
geom=next(x for x in json.loads((p/'APERTURE_GEOMETRY.json').read_text())['cases']['231717326']['sectors'] if x['sector']==97)
pos=next(x for x in json.loads((p/'LC_CENTROID_RESULT.json').read_text())['sectors'] if x['sector']==97)
bud=next(x for x in json.loads((p/'tic-photometry/RESULT.json').read_text())['sectors'] if x['sector']==97)
assert geom['fits_sha256']==pos['fits_sha256']==bud['original_fits_sha256']
origin=[int(geom['WCS'][k]) for k in ('CRVAL1P','CRVAL2P')]
mask=[(origin[0]+c,origin[1]+r) for r,c in geom['optimal_pixel_indices_zero_based']];assert len(mask)==len(set(mask))==geom['optimal_pixels']
required=bud['required_neighbour_capture_times_intrinsic_eclipse_nominal'];ft=bud['FLFRCSAP'];results=[]
for offset in (0,44):
 m=[(a+offset,b) for a,b in mask];res={}
 for name,key in [('target','conditional_target_raw_pixel'),('neighbour','conditional_neighbor_raw_pixel')]:
  x,y=pos[key];x+=offset
  model,e,refs=env.field_planes(4,1,x,y,models)
  res[name]=env.envelope(model,e,m,x,y)|{'nominal_xy':[x,y],'model_receipts':refs}
 for name in ('target','neighbour'):
  assert res[name]['discrete_samples']>=81
 n=res['neighbour'];t=res['target']
 results.append({'offset_alternative_rawx':offset,'positions':res,'target_actual_FLFRCSAP':ft,'target_model_contains_header_nominal':t['in_stamp_min']<=ft<=t['in_stamp_max'],'minimum_intrinsic_eclipse_given_largest_finite_model_capture_nominal':required/n['in_stamp_max'],'minimum_intrinsic_eclipse_given_largest_illustrative_capture':required/n['illustrative_error_box_max'] if n['illustrative_error_box_max'] else None,'conditional_required_capture_times_eclipse':required,'no_source_exclusion':True})
print(json.dumps({'scope':'CONDITIONAL_FINITE_MODEL_STAMP_RESPONSE_NOT_ASTROPHYSICAL_BOUND','source_sha256':sourcepins,'input_sha256':pinfiles,'plan_sha256':H((d/'PLAN.json').read_bytes()),'models':nodes,'alternatives':results,'S98_model_availability':'INDEX_TIMEOUT_NOT_PROCESSED','global_prf_tail_bound':None,'coordinate_convention_certified':False,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True,allow_nan=False))
