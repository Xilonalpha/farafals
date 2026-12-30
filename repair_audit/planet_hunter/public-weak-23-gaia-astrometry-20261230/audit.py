"""Approved 23 public astrometric rows only, exact ID and conditional sky-motion diagnostics."""
import collections,hashlib,io,json,re,xml.etree.ElementTree as ET,math,csv,ast,contextlib
from pathlib import Path
import numpy as np
from scipy.optimize import minimize_scalar
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();pr=(P/'PLAN.json').read_bytes();assert H(pr)=='829e2c01dd4207a222188c75d7c4925e4c2a2cbafd4d46aaae312ffe8bf69d65';plan=json.loads(pr)
b=(R/'public-paired-position-qualification/LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json').read_bytes();assert H(b)==plan['source_map_sha256'];a=json.loads(b);w=(R/'public-paired-astronomical-qualification/LOCAL_FROZEN_WEAK_50PPM.json').read_bytes();assert H(w)==plan['weak_roster_sha256'];weak=set(json.loads(w));assert len(weak)==25
by={r['dr3'][0]:r['tic']for r in a if r['tic'] in weak and len(r['dr3'])==1 and len(r['dr2'])==1};assert len(by)==23
q=(P/'LOCAL_PUBLIC_ASTRO.adql').read_bytes();assert H(q)==plan['query_sha256'];assert (P/'ASTRO.exit').read_text().strip()=='0' and (P/'ASTRO.transfer').read_text().startswith('http=200 ')
raw=(P/'ASTRO.xml').read_bytes();assert H(raw)=='926f58c669d4fe5d6fdcdb1bd2f3cb62ea3fffed6a70c134d97619a12f6eb031';assert b'<!DOCTYPE' not in raw.upper() and b'<!ENTITY' not in raw.upper();root=ET.fromstring(raw);resource=[r for r in root.findall('.//{*}RESOURCE')if r.attrib.get('type')=='results'];assert len(resource)==1;r=resource[0];statuses=[i.attrib.get('value')for i in r.findall('{*}INFO')if i.attrib.get('name')=='QUERY_STATUS'];assert statuses==['OK','OVERFLOW'];echo=[i.attrib.get('value','').strip()for i in r.findall('{*}INFO')if i.attrib.get('name')=='QUERY'];assert len(echo)==1 and echo[0]==q.decode().strip()
t=r.find('{*}TABLE');cols=[f.attrib['name']for f in t.findall('{*}FIELD')];assert len(cols)==len(set(cols))==31;rows={}
for tr in t.findall('.//{*}TR'):
 td=tr.findall('{*}TD');assert len(td)==len(cols);x=dict(zip(cols,(c.text or ''for c in td)));g=int(x['source_id']);assert g not in rows;rows[g]=x
assert len(rows)==len(by)==23 and rows.keys()==by.keys();assert all(float(x['ref_epoch'])==2016 for x in rows.values())
# Independent raw ID check with SQLite; exact integers, not floating-point aliases.
import sqlite3
with sqlite3.connect(':memory:')as db:
 db.executescript('create table e(g integer primary key);create table a(g integer primary key);');db.executemany('insert into e values (?)',[(g,)for g in by]);db.executemany('insert into a values (?)',[(g,)for g in rows]);assert db.execute('select count(*) from e join a using(g)').fetchone()[0]==23;assert db.execute('select count(*) from (select g from e except select g from a)').fetchone()[0]==0
# Same proven barycentric model and covariance implementation; no source-specific tuning.
s=(R/'audit_mast_gaia_recovery.py').read_bytes();assert H(s)=='abeb60f29b332cad55bc953b6f70c2a4476022da8f74f5e04c056133c1d7f6a4';funcs=[n for n in ast.parse(s).body if isinstance(n,ast.FunctionDef)and n.name in {'triad','ang','propagate','jac'}];assert len(funcs)==4;m2r=math.pi/(180*3600*1000);Au=977792221.680789;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_prior_gaia_locator','exec'),globals())
params=['ra','dec','parallax','pmra','pmdec'];gcoords={};motions=[];sigmas=[];pmchecks=[];covok=0;badcov=0;sol=collections.Counter();dup=0;ruwe=[];jacerr=[]
for g,x in rows.items():
 sol[int(x['astrometric_params_solved'])]+=1;dup+=x['duplicated_source'] in ('1','true','True','T');ruwe.append(float(x['ruwe']));v=np.array([float(x[k])for k in params]);err=np.array([float(x[k+'_error'])for k in params]);C=np.eye(5)
 for i in range(5):
  for j in range(i+1,5):C[i,j]=C[j,i]=float(x[params[i]+'_'+params[j]+'_corr'])
 assert np.isfinite(v).all() and np.isfinite(err).all() and (err>0).all() and np.isfinite(C).all() and (abs(C)<=1).all();cov=np.outer(err,err)*C
 if np.min(np.linalg.eigvalsh(cov))<=0:badcov+=1;continue
 covok+=1;ra,de=np.deg2rad(v[:2]);p,pmra,pmdec=v[2:];rv=float(x['radial_velocity'])if x['radial_velocity']else 0.;pred={}
 for ep in (2000,2016,2021,2026):
  st,J=jac(ra,de,p,pmra,pmdec,rv,ep-2016,0.5);_,J2=jac(ra,de,p,pmra,pmdec,rv,ep-2016,1.);co=J@cov@J.T;assert min(np.linalg.eigvalsh(co))>0;pred[ep]=st;sigmas.append(float(np.sqrt(max(np.linalg.eigvalsh(co)))));jacerr.append(float(np.max(abs(J-J2))))
 gcoords[by[g]]={'params':(ra,de,p,pmra,pmdec,rv),'cov':cov,'pred':pred,'rv_measured':bool(x['radial_velocity']),'pm':float(math.hypot(pmra,pmdec))};motions.append(float(math.hypot(pmra,pmdec)));pmchecks.append(bool(x['radial_velocity']))
# Reconstruct exact paired public visit keys without rerunning geometry or reading any protected file.
f=R/'public-late-multisector-precision/audit.py';src=f.read_text();assert H(src.encode())=='f993f7986648cbe1f9619d5f32dbfdf5c4ae720eb6089d4121ba65e4600927a5';env={'__file__':str(f)}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(src[:src.index('baseline=[r for r in pairs')],str(f),'exec'),env)
pairs=[r for r in env['pairs']if r[0]in weak];assert len(pairs)==64;visits={(t,*x)for t,x,y,*_ in pairs}|{(t,*y)for t,x,y,*_ in pairs};assert len(visits)==82
res=collections.defaultdict(list);seccount=collections.Counter();known={};times={};coords={};unmatched=set();fit_at_boundary=0;fitres=[];fit_uncert=[]
def sep(a,b):return float(np.rad2deg(np.arctan2(np.linalg.norm(np.cross(a,b)),np.dot(a,b)))*3600)
zero=np.zeros(5)
for sec in (31,32,33,34,105,106,107,108,109):
 if sec==109:f=R/'public-sector109-complete/planned.txt';data=f.read_bytes();receipt=next(x for x in json.loads((R/'public-sector109-complete/ACQUISITION.json').read_bytes())['receipts']if x['label']=='planned');assert H(data)==receipt['sha256']
 else:data,receipt=env['safe_file']('targetlist',sec);assert data is not None
 for x in csv.DictReader(z for z in data.decode().splitlines()if z.strip()and not z.startswith('#')):
  t=int(x['TICID']);k=(t,sec,int(x['Camera']),int(x['CCD']))
  if k not in visits:continue
  q=triad(*np.deg2rad([float(x['RA']),float(x['Dec'])]))[0];coords[t,sec]=q
  if t not in gcoords:unmatched.add(t);continue
  c=gcoords[t];seccount[sec]+=1
  for ep,u in c['pred'].items():res[ep].append(sep(q,u))
  # Best-fitting epoch is a descriptive diagnostic, NOT the actual observation epoch or identity proof.
  def fun(ep):return sep(q,propagate(*c['params'],float(ep)-2016,zero))**2
  fit=minimize_scalar(fun,bounds=(1990,2040),method='bounded',options={'xatol':1e-8});assert fit.success;epoch=float(fit.x);rr=math.sqrt(float(fit.fun));st,J=jac(*c['params'],epoch-2016,0.5);co=J@c['cov']@J.T;sig=float(np.sqrt(max(np.linalg.eigvalsh(co))))
  assert abs(rr-sep(q,st))<1e-8 and sig>0;times[t,sec]={'epoch':epoch,'residual_arcsec':rr,'sigma_mas':sig};fitres.append(rr);fit_uncert.append(sig);fit_at_boundary+=epoch<1990.001 or epoch>2039.999
assert len(coords)==82 and len(times)==sum(seccount.values());assert all(len(z)==len(times)for z in res.values())
diffs=[];large=[];delta_res=[]
for t,x,y,*_ in pairs:
 a0,b0=x[0],y[0];delta=sep(coords[t,a0],coords[t,b0]);diffs.append(delta)
 if t not in gcoords:continue
 ca,cb=times[t,a0],times[t,b0];c=gcoords[t];st=propagate(*c['params'],ca['epoch']-2016,zero);en=propagate(*c['params'],cb['epoch']-2016,zero);expected=sep(st,en);delta_res.append(abs(delta-expected))
 if delta>21:
  large.append({'nominal_separation_arcsec':delta,'observed_DR3_proper_motion_mas_per_year':c['pm'],'RV_measured':c['rv_measured'],'early_fitted_epoch_hypothesis':ca['epoch'],'late_fitted_epoch_hypothesis':cb['epoch'],'fitted_epoch_difference_years':cb['epoch']-ca['epoch'],'early_cross_track_arcsec':ca['residual_arcsec'],'late_cross_track_arcsec':cb['residual_arcsec'],'conditional_model_separation_arcsec':expected,'absolute_separation_residual_arcsec':abs(delta-expected),'conditional_model_sigma_mas_early_late':[ca['sigma_mas'],cb['sigma_mas']],'no_observation_epoch_certification':True,'physical_association_not_certified':True})
assert len(large)==1 and abs(max(diffs)-24.294639221663903)<1e-7
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(pr),'response_sha256':H(raw),'response_bytes':len(raw),'HTTP_status':200,'provider_statuses':statuses,'exact_expected_ID_set_matches':len(rows),'provider_completion_asserted':False,'independent_SQLite_count_parity':True,'astrometric_parameter_solutions':dict(sol),'complete_positive_covariance':covok,'nonpositive_covariance':badcov,'RV_present':sum(pmchecks),'RV_missing':len(pmchecks)-sum(pmchecks),'duplicated_source_flag_rows':dup,'ruwe_range':[min(ruwe),max(ruwe)],'proper_motion_mas_per_year':{'min':min(motions),'median':float(np.median(motions)),'max':max(motions)},'conditional_trajectory_covariance_sigma_mas_max_hypotheses':max(sigmas),'jacobian_step_halving_max_abs_error':max(jacerr),'weak_hosts':len(weak),'weak_visits':len(visits),'weak_pairs':len(pairs),'weak_targets_without_nominal_DR3':len(unmatched),'conditional_astrometric_visits':len(times),'conditional_pair_comparisons':len(delta_res),'planned_coordinate_residual_arcsec_by_hypothetical_epoch':{ep:{'median':float(np.median(z)),'max':max(z)}for ep,z in res.items()},'fitted_epoch_cross_track_residual_arcsec':{'median':float(np.median(fitres)),'max':max(fitres),'fit_at_bound':fit_at_boundary},'largest_nominal_discrepancy':large[0],'observation_epoch_not_certified':True,'no_spacecraft_parallax_projection':True,'no_physical_cross_release_bridge':True,'no_aperture_or_neighbourhood_certification':True,'protected_access':False,'photometry_downloads':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
