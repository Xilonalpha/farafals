"""Official illustrative saturation context on unchanged public precision strata."""
import collections,contextlib,io,json,hashlib,math,csv
from fractions import Fraction as F
from pathlib import Path
import numpy as np
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'SATURATION_PLAN.json').read_bytes();plan=json.loads(raw);src=(P/'audit.py').read_bytes();assert H(src)==plan['prior_audit_sha256'];assert H((P/'RESULT.json').read_bytes())==plan['prior_result_sha256'];env={'__file__':str(P/'audit.py')}
# Reuse prior public-pair parse code directly, without rerunning the matching or sky model.
f=R/'public-late-multisector-precision/audit.py';s=f.read_text();assert H(s.encode())=='f993f7986648cbe1f9619d5f32dbfdf5c4ae720eb6089d4121ba65e4600927a5';env={'__file__':str(f)}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(s[:s.index('baseline=[r for r in pairs')],str(f),'exec'),env)
pairs=env['pairs'];assert len(pairs)==14869;visits={(t,*x)for t,x,y,*_ in pairs}|{(t,*y)for t,x,y,*_ in pairs};assert len(visits)==20154;mag={}
for sec in (31,32,33,34,105,106,107,108,109):
 if sec==109:f=R/'public-sector109-complete/planned.txt';b=f.read_bytes();receipt=next(x for x in json.loads((R/'public-sector109-complete/ACQUISITION.json').read_bytes())['receipts']if x['label']=='planned');assert H(b)==receipt['sha256']
 else:b,receipt=env['safe_file']('targetlist',sec);assert b is not None
 for x in csv.DictReader(z for z in b.decode().splitlines()if z.strip()and not z.startswith('#')):
  t=int(x['TICID']);k=(t,sec,int(x['Camera']),int(x['CCD']))
  if k not in visits:continue
  val=float(x['Tmag']);assert math.isfinite(val)and k not in mag;mag[k]=val
assert len(mag)==len(visits)
def peak(m,f):return 15000*2*10**(0.4*(10-m))*f/200000
# Well ratio is dimensionless, approximately bloom rows in published first-order model when heavily saturated; not a hard physical bound.
stat={}
for dep in (50,80,120,300,800):
 ss=[r for r in pairs if r[3][1] is not None and r[4][1] is not None and max((F(71,10)*F(r[3][1]))**2,(F(71,10)*F(r[4][1]))**2)<=F(dep**2*14)];ts={r[0]for r in ss};v={(t,*x)for t,x,y,*_ in ss}|{(t,*y)for t,x,y,*_ in ss};m=[mag[z]for z in v];both={t for t,x,y,*_ in ss if peak(mag[t,*x],.2)>1 and peak(mag[t,*y],.2)>1};both_non={t for t,x,y,*_ in ss if peak(mag[t,*x],.4)<=1 and peak(mag[t,*y],.4)<=1};vs=[(peak(mag[z],.2),peak(mag[z],.4))for z in v];stat[dep]={'hosts':len(ts),'pairs':len(ss),'visits':len(v),'Tmag_min_max':[min(m),max(m)],'Tmag_median':float(np.median(m)),'visits_peak_well_ratio_gt1_even_fraction_0p2':sum(a>1 for a,b in vs),'visits_peak_well_ratio_le1_even_fraction_0p4':sum(b<=1 for a,b in vs),'hosts_with_at_least_one_pair_both_gt1_even_fraction_0p2':len(both),'hosts_with_at_least_one_pair_both_le1_even_fraction_0p4':len(both_non),'peak_well_ratio_range_fraction_0p2_0p4':[min(a for a,b in vs),max(b for a,b in vs)]}
assert stat[50]['pairs']==52 and stat[50]['hosts']==25 and stat[50]['hosts_with_at_least_one_pair_both_gt1_even_fraction_0p2']==25;assert stat[50]['hosts_with_at_least_one_pair_both_le1_even_fraction_0p4']==0
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'strata':stat,'saturation_context_not_measured_per_cadence':True,'no_new_filter':True,'missing_actual_aperture_PRF_and_quality_bits':True,'protected_access':False,'photometry_downloads':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
