"""Conditional nominal public cohort geometry and flux context. Not null certification."""
import collections,contextlib,io,json,hashlib,ast,math,datetime as dt,csv,functools
from pathlib import Path
from fractions import Fraction as F
import numpy as np
from scipy.optimize import milp,LinearConstraint,Bounds
from scipy.sparse import csr_matrix
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw)
for n,h in plan['sources'].items():assert H((R/n).read_bytes())==h,n
f=R/'public-weak-23-gaia-astrometry/audit.py';s=f.read_text();env={'__file__':str(f)}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(s[:s.rindex('print(json.dumps(')],str(f),'exec'),env)
gc,coords,pairs,visits,sep=map(env.get,('gcoords','coords','pairs','visits','sep'));assert len(gc)==23 and len(pairs)==64 and len(visits)==82
cal=json.loads((R/'public-weak-23-gaia-astrometry/CALENDAR_PLAN.json').read_bytes());dates=cal['sector_calendar_UTC_day_resolution'];year=lambda x:2000+(dt.datetime.fromisoformat(x)-dt.datetime(2000,1,1,12)).total_seconds()/(365.25*86400);lo=min(year(a)for a,b in dates.values());hi=max(year(b)for a,b in dates.values());triad,prop=map(env.get,('triad','propagate'));m2r,Au=map(env.get,('m2r','Au'));zero=np.zeros(5);by={};radii=[];delta=hi-lo
# For r0*(1+k*t)+mu*t, orthogonal components, atan2(|mu|*|t|,1+k*t) is monotone in |t| when positive radial term, derivative |mu|/(...) >0. Both endpoints exact conditional bound for interval after J2016. No covariance confidence bound assumed.
for t,c in gc.items():
 ra,de,plx,pmra,pmdec,rv=c['params'];r=triad(ra,de)[0];k=rv*plx/Au;mu=math.hypot(pmra,pmdec)*m2r;assert lo>2016 and min(1+k*(lo-2016),1+k*(hi-2016))>0
 bound=math.degrees(math.atan2(mu*(hi-2016),1+k*(hi-2016)))*3600;ex=sep(r,prop(*c['params'],hi-2016,zero));assert abs(bound-ex)<1e-8
 for ep in np.linspace(lo,hi,17):assert sep(r,prop(*c['params'],ep-2016,zero))<=bound+1e-8
 by[t]=(r,bound);radii.append(bound)
low=[];ref=[];at_mid=[]
for i,t in enumerate(sorted(by)):
 for u in sorted(by)[i+1:]:
  a,x=by[t];b,y=by[u];z=sep(a,b);ref.append(z);lower=max(0,z-x-y);low.append(lower);at_mid.append(sep(prop(*gc[t]['params'],(lo+hi)/2-2016,zero),prop(*gc[u]['params'],(lo+hi)/2-2016,zero)));assert at_mid[-1]>=lower-1e-8
assert len(low)==len(ref)==253
# Current context eligibility unchanged: full 52 and covered subset only, no removal from cohort.
sel=[r for r in pairs if r[3][1] is not None and r[4][1] is not None and max((F(71,10)*F(r[3][1]))**2,(F(71,10)*F(r[4][1]))**2)<=F(50**2*14)];assert len(sel)==52 and len({t for t,*_ in sel})==25
sub=[r for r in sel if r[0]in gc];assert len({r[0]for r in sub})==23
# Reuse previous exact finite hypergraph branching, not a heuristic solver acceptance.
f=R/'public-late-multisector-precision/exact_capacity.py';s=f.read_text();func=[x for x in ast.parse(s).body if isinstance(x,ast.FunctionDef)and x.name=='solve'];assert len(func)==1;exec(compile(ast.Module(body=func,type_ignores=[]),'exact_prior_solver','exec'),globals());cap=env['env']['capacity']
full=cap(sel);cov=cap(sub);fullproof=solve(sel,full);covproof=solve(sub,cov);assert fullproof['exact_max']==16
# Signed (not converted between bands) nominal G/T differences and weak-transit brightness context.
mag=collections.defaultdict(list);T=[];D=[];g_by_t={env['by'][g]:float(x['phot_g_mean_mag'])for g,x in env['rows'].items()};assert g_by_t.keys()==gc.keys()
for t,s,cam,ccd in visits:
 pass
for s in (31,32,33,34,105,106,107,108,109):
 if s==109:b=(R/'public-sector109-complete/planned.txt').read_bytes();receipt=next(x for x in json.loads((R/'public-sector109-complete/ACQUISITION.json').read_bytes())['receipts']if x['label']=='planned');assert H(b)==receipt['sha256']
 else:b,receipt=env['env']['safe_file']('targetlist',s);assert b is not None
 for x in csv.DictReader(z for z in b.decode().splitlines()if z.strip()and not z.startswith('#')):
  t=int(x['TICID']);k=(t,s,int(x['Camera']),int(x['CCD']))
  if k not in visits:continue
  val=float(x['Tmag']);mag[t].append(val);T.append(val)
  if t in gc:D.append(g_by_t[t]-val)
assert len(T)==82 and len(D)==74
# Equal total flux capture, complete eclipse from single neighbour. Exact apparent T magnitude contrast condition r/(1+r)>=d: r>=d/(1-d). Not a bound absent aperture fractions.
thresholds={}
for dep in (50,80,120,300,800):
 d=dep/1e6;dtmag=-2.5*math.log10(d/(1-d));thresholds[dep]={'equal_capture_max_delta_Tmag':dtmag,'target_Tmag_plus_delta_range':[min(T)+dtmag,max(T)+dtmag]}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'astrometric_members':23,'all_possible_member_pairs':len(low),'trajectory_interval_approx_julian_year':[lo,hi],'nominal_angular_excursion_arcsec_max':max(radii),'reference_separation_arcsec_min':min(ref),'conditional_triangle_lower_arcsec_min':min(low),'conditional_pairs_lower_le_60_arcsec':sum(x<=60 for x in low),'conditional_pairs_lower_le_120_arcsec':sum(x<=120 for x in low),'conditional_not_confidence_bound':True,'missing_radial_velocity_conditional_zero':9,'no_spacecraft_parallax':True,'full_frozen_capacity':fullproof,'covariance_available_subset_only_capacity':covproof,'two_missing_members_remain_frozen':True,'Tmag_range_for_82_visits':[min(T),max(T)],'G_minus_T_range_not_flux_conversion':[min(D),max(D)],'equal_capture_complete_eclipse_flux_context':thresholds,'neighbourhood_unobserved':True,'physical_independence_certified':False,'protected_access':False,'new_network_requests':0,'photometry_downloads':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
