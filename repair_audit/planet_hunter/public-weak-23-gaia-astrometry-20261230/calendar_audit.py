"""Independent nominal mission calendar check of existing public astrometry; no FITS."""
import pathlib,json,hashlib,contextlib,io,datetime as dt,math,collections
import numpy as np
from scipy.optimize import minimize_scalar
P=pathlib.Path(__file__).resolve().parent;H=lambda b:hashlib.sha256(b).hexdigest();p=(P/'CALENDAR_PLAN.json').read_bytes();cal=json.loads(p);src=(P/'audit.py').read_bytes();assert H(src)==cal['prior_audit_sha256'];assert H((P/'RESULT.json').read_bytes())==cal['prior_result_sha256'];env={'__file__':str(P/'audit.py')}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(src.decode()[:src.decode().rindex('print(json.dumps(')],str(P/'audit.py'),'exec'),env)
gc,coords,pairs,times=map(env.get,('gcoords','coords','pairs','times'));sep=env['sep'];prop=env['propagate'];zero=np.zeros(5)
def year(x):return 2000+(dt.datetime.fromisoformat(x)-dt.datetime(2000,1,1,12)).total_seconds()/(365.25*86400)
sectors={int(k):tuple(map(year,v))for k,v in cal['sector_calendar_UTC_day_resolution'].items()};fixed={};w=[];outside=0
for (t,s),q in coords.items():
 if t not in gc:continue
 lo,hi=sectors[s];mid=(lo+hi)/2;c=gc[t];f=lambda ep:sep(q,prop(*c['params'],float(ep)-2016,zero))**2;v=prop(*c['params'],mid-2016,zero);ff=minimize_scalar(f,bounds=(lo,hi),method='bounded',options={'xatol':1e-8});assert ff.success
 fixed[t,s]={'mid':mid,'v':v,'residual':math.sqrt(f(mid)),'min_interval_residual':math.sqrt(min(f(lo),f(hi),float(ff.fun))),'epoch_within':lo<=times[t,s]['epoch']<=hi};w.append(fixed[t,s]);outside+=not w[-1]['epoch_within']
assert len(w)==74
large=[]
for t,x,y,*_ in pairs:
 if t not in gc:continue
 a,b=x[0],y[0];d=sep(coords[t,a],coords[t,b]);
 if d<=21:continue
 c=gc[t];lo,hi=sectors[a];lo2,hi2=sectors[b];f1,f2=fixed[t,a],fixed[t,b];expected=sep(f1['v'],f2['v']);endpoints=[sep(prop(*c['params'],e1-2016,zero),prop(*c['params'],e2-2016,zero))for e1 in (lo,hi)for e2 in (lo2,hi2)];large.append({'early_sector':a,'late_sector':b,'observed_nominal_separation_arcsec':d,'fixed_calendar_midpoint_separation_arcsec':expected,'absolute_difference_arcsec':abs(d-expected),'endpoint_combinations_separation_arcsec':[min(endpoints),max(endpoints)],'fits_within_endpoint_range':min(endpoints)<=d<=max(endpoints),'early_midpoint_residual_arcsec':f1['residual'],'late_midpoint_residual_arcsec':f2['residual'],'early_min_calendar_interval_residual_arcsec':f1['min_interval_residual'],'late_min_calendar_interval_residual_arcsec':f2['min_interval_residual'],'early_free_epoch_inside_calendar_interval':f1['epoch_within'],'late_free_epoch_inside_calendar_interval':f2['epoch_within']})
assert len(large)==1
print(json.dumps({'scope':cal['scope'],'calendar_plan_sha256':H(p),'visits':len(w),'fixed_midpoint_residual_arcsec':{'median':float(np.median([r['residual']for r in w])),'max':max(r['residual']for r in w)},'min_calendar_interval_residual_arcsec':{'median':float(np.median([r['min_interval_residual']for r in w])),'max':max(r['min_interval_residual']for r in w)},'free_fitted_epoch_outside_calendar_interval':outside,'largest_nominal_discrepancy':large[0],'actual_FITS_epoch_verified':False,'target_list_coordinate_epoch_verified':False,'protected_access':False,'new_target_requests':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
