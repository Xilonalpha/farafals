"""Descriptive audit of provider overflow-marked public exact-id rows, not certified astrometry."""
import ast,collections,hashlib,json,pathlib,math,xml.etree.ElementTree as ET
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'ASTRO.csv').read_bytes();assert H(raw)=='25ba5a33066786b3d130b472869723238d96a1f093f92faa47cdfb4d3314f686';assert b'<!DOCTYPE' not in raw.upper() and b'<!ENTITY' not in raw.upper()
root=ET.fromstring(raw);resource=[r for r in root.findall('.//{*}RESOURCE')if r.attrib.get('type')=='results'];assert len(resource)==1
r=resource[0];status=[i.attrib.get('value')for i in r.findall('{*}INFO')if i.attrib.get('name')=='QUERY_STATUS'];assert status==['OK','OVERFLOW']
table=r.find('{*}TABLE');cols=[f.attrib['name']for f in table.findall('{*}FIELD')];assert len(cols)==31 and len(set(cols))==31
rows=[]
for tr in table.findall('.//{*}TR'):
 td=tr.findall('{*}TD');assert len(td)==len(cols);rows.append(dict(zip(cols,(c.text or ''for c in td))))
am=(P.parent/'public-identity-qualification/PUBLIC_ALL_221_ALIAS_MAP.json').read_bytes();assert H(am)=='538431c4e7e3f8f2dac7fd791261273167203864c40a5b5a75e8fa90e6458ab0'
ids={r['paper_dr3']:r['tic']for r in json.loads(am)};assert len(ids)==221
by={int(r['source_id']):r for r in rows};assert len(by)==len(rows)==len(ids)==221 and by.keys()==ids.keys();assert all(float(r['ref_epoch'])==2016. for r in rows)
frozen=(P.parent/'LOCAL_FROZEN_SB2_FRAME.json').read_bytes();assert H(frozen)=='b9179a6fde4cc0135fc4157742769ba2d93c9d736cbf3d688ea68588a8483977';sub={r['gaia_dr3']for r in json.loads(frozen)};assert len(sub)==135 and sub<=ids.keys()
s=(R/'audit_mast_gaia_recovery.py').read_bytes();assert H(s)=='abeb60f29b332cad55bc953b6f70c2a4476022da8f74f5e04c056133c1d7f6a4'
funcs=[n for n in ast.parse(s).body if isinstance(n,ast.FunctionDef)and n.name in {'triad','ang','propagate','jac'}];assert len(funcs)==4
m2r=math.pi/(180*3600*1000);Au=977792221.680789;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_prior_gaia_locator','exec'),globals())
params=['ra','dec','parallax','pmra','pmdec'];covs={};coords={}
def evaluate(w):
 c=collections.Counter();motions=[]
 for g in sorted(w):
  x=by[g];c['rows']+=1;c['five_solution']+=int(x['astrometric_params_solved'])==31;c['six_solution']+=int(x['astrometric_params_solved'])==95;c['radial_velocity_present']+=bool(x['radial_velocity']);c['duplicated_source_true']+=x['duplicated_source'] in ('1','true','True')
  try:
   rr=np.array([float(x[k])for k in params]);err=np.array([float(x[k+'_error'])for k in params]);C=np.eye(5)
   for i in range(5):
    for j in range(i+1,5):C[i,j]=C[j,i]=float(x[params[i]+'_'+params[j]+'_corr'])
   assert np.all(np.isfinite(rr))and np.all(np.isfinite(err))and np.all(err>0)and np.all(np.isfinite(C))and np.all(abs(C)<=1)
   c['complete_five_parameter_block']+=1;cov=np.outer(err,err)*C;assert np.min(np.linalg.eigvalsh(cov))>0
   c['positive_definite_five_parameter_block']+=1;covs[g]=cov;coords[g]=rr
   motions.append(float(math.hypot(*rr[3:])))
  except(ValueError,TypeError,AssertionError):c['incomplete_or_nonpositive_covariance']+=1
 return dict(c,median_PM_mas_per_year=float(np.median(motions)),max_PM_mas_per_year=max(motions))
allc=evaluate(ids);subc=evaluate(sub)
w=(P.parent/'public-identity-qualification/LOCAL_OBSERVATION_WITNESS.json').read_bytes();assert H(w)=='d7443c4680301a85339799afe77821d028dff8287e21435047845e74a007cb2e';w=json.loads(w);assert len(w)==126
# Conditional barycentric displacement, no RV measured for this sample and not full spacecraft parallax.
from scipy.spatial.distance import pdist
tic_to_g={t:g for g,t in ids.items()}
deltas=[];sigmas=[];jacerrs=[];positions=0
for a in w:
 g=tic_to_g[a['tic']]
 if g not in covs:continue
 ra,de,plx,pmra,pmdec=coords[g];ra,de=np.deg2rad([ra,de]);cov=covs[g];start=triad(ra,de)[0]
 for v in a['visits']:
  # CAOM MJD midpoint converted to an approximate Julian-year label, not a spacecraft time-system conversion.
  year=2000+((v['t_min']+v['t_max'])/2-51544.5)/365.25;delta=year-2016
  vr,J=jac(ra,de,plx,pmra,pmdec,0.,delta,1.);_,J2=jac(ra,de,plx,pmra,pmdec,0.,delta,.5)
  a2,d2=ang(vr);_,u1,u2=triad(a2,d2);c2=J2@cov@J2.T;vals=np.linalg.eigvalsh(c2);assert vals[0]>0
  # Independent vectorized unit-direction difference to first order, no perspective term.
  r0,t1,t2=triad(ra,de);p0=r0+delta*m2r*(pmra*t1+pmdec*t2);p0/=np.linalg.norm(p0);assert np.linalg.norm(p0-vr)<1e-14
  sep=math.degrees(math.atan2(float(np.linalg.norm(np.cross(start,vr))),float(start@vr)))*3600
  deltas.append(sep);sigmas.append(math.sqrt(float(vals[-1])));jacerrs.append(float(np.max(abs(J-J2))));positions+=1
# Only distances between documented PUBLIC SB2 targets, not Gaia background neighbourhoods.
u=np.array([triad(*np.deg2rad(coords[g][:2]))[0]for g in sorted(sub)if g in coords]);chord=pdist(u,metric='euclidean');sep=np.rad2deg(2*np.arcsin(np.clip(chord/2,0,1)))*3600
out=dict(scope='PUBLIC_ASTROMETRIC_ROWS_PROVIDER_OVERFLOW_DESCRIPTIVE_ONLY',input_sha256=H(raw),provider_query_status=status,expected_exact_IDs=221,returned_exact_IDs=221,identity_set_complete_by_exact_equality=True,provider_completion_asserted=False,whole_catalog=allc,frozen_frame=subc,conditional_barycentric_witness_positions=positions,conditional_zero_RV_all=True,conditional_displacement_arcsec_median=float(np.median(deltas)),conditional_displacement_arcsec_max=max(deltas),conditional_largest_sigma_mas_max=max(sigmas),jacobian_step_halving_max_abs_error=max(jacerrs),independent_vector_parity=True,public_panel_pair_separation_arcsec_min=float(sep.min()),public_panel_pairs_21arcsec=int(np.sum(sep<=21)),public_panel_pairs_42arcsec=int(np.sum(sep<=42)),public_panel_pairs_60arcsec=int(np.sum(sep<=60)),bridge_requests_executed=0,bridge_validation='UNAVAILABLE_PROVIDER_OVERFLOW_STOP_RULE',neighbourhood_physical_certification=False,spacecraft_parallax_applied=False,protected_access=False,photometry_access=False,certified_independent_nulls=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,sort_keys=True,indent=2))
