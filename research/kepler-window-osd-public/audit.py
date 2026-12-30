import csv,collections,hashlib,json,pathlib,decimal,math,io,re
import numpy as np
here=pathlib.Path(__file__).resolve().parent;p=json.loads((here/'PLAN.json').read_bytes())
def load(f,sha):
 b=f.read_bytes();assert hashlib.sha256(b).hexdigest()==sha;return b
H=lambda b:hashlib.sha256(b).hexdigest()
raw=load(here.parent/'kepler-dr25-searched/STELLAR_ROWS.csv',p['stellar_original_sha256']);orig=list(csv.DictReader(io.StringIO(raw.decode())));assert len(orig)==200038
sql=load(here/'TPS_SUPPLEMENT.sql',p['stellar_supplement_query_sha256']);source=load(here/'TPS_SUPPLEMENT.csv',p['supplement_sha256']);assert len(source)==p['supplement_bytes']
sup=list(csv.DictReader(io.StringIO(source.decode())));assert len(sup)==len(orig)==200038
assert all(None not in r and all(v is not None for v in r.values()) for r in sup)
keys=[int(r['kepid']) for r in orig];assert keys==sorted(keys) and len(set(keys))==len(keys)
assert [int(r['kepid']) for r in sup]==keys
all_d='01p5 02p0 02p5 03p0 03p5 04p5 05p0 06p0 07p5 09p0 10p5 12p0 12p5 15p0'.split(); old={'01p5','02p0','03p0','06p0'};expected=['kepid']+[prefix+d for prefix in ['mesthres','rrmscdpp'] for d in all_d if d not in old]+['timeout'+d for d in all_d]+['timeoutsumry','cdppslplong','cdppslpshrt'];assert list(sup[0])==expected
na=load(here/'DR25_DEModel_NoisyTargetList.txt',p['noisy_list_sha256']);nl=[l.strip() for l in na.decode().splitlines() if l.strip() and not l.startswith('#')];assert len(nl)==8629 and all(re.fullmatch(r'\d{9}',s) for s in nl);noisy={int(s) for s in nl};assert len(noisy)==8629
f=json.loads(load(here.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json',p['frame_sha256']));a=json.loads(load(here.parent/'kepler-gaia-dr2-public/PRIVATE_DR2_IDENTITY_FRAME.json',p['dr2_frame_sha256']));frame={r['kic'] for r in f};alias={r['kic'] for r in a};assert len(frame)==1189 and len(alias)==809 and alias<=frame and frame<=set(keys)
def dec(x):
 if not x.strip():return None
 try:v=decimal.Decimal(x);return v if v.is_finite() else None
 except decimal.InvalidOperation:return None
def duration(s):return float(s.replace('p','.'))
def fval(x):
 d=dec(x);return float(d) if d is not None else None
nom=decimal.Decimal('7.1');z=decimal.Decimal(0)
groups={name:collections.Counter() for name in ['whole_public','cohort_1189','alias_809']};by_duration={name:{d:collections.Counter() for d in all_d} for name in groups};longs=collections.defaultdict(list);err=collections.defaultdict(list);shorts=collections.defaultdict(list)
for r,s in zip(orig,sup):
 k=int(r['kepid']);q={**r,**s};targets=['whole_public']+(['cohort_1189'] if k in frame else [])+(['alias_809']if k in alias else [])
 m=[dec(q['mesthres'+d]) for d in all_d];cd=[fval(q['rrmscdpp'+d]) for d in all_d];t=[dec(q['timeout'+d]) for d in all_d];summary=dec(q['timeoutsumry']);ss=fval(q['cdppslpshrt']);sl=fval(q['cdppslplong'])
 all_nom=all(x==nom for x in m);all_timeout0=all(x==z for x in t);all_cd=all(x is not None and x>0 for x in cd);all_old=all(m[i]==nom for i,d in enumerate(all_d) if d in old);summary_known=summary in (z,decimal.Decimal(1))
 # Trace actual stored summary consistency and all raw catalogue states, not newly tuned thresholds.
 for g in targets:
  c=groups[g];c['rows']+=1;c['all_four_previous_nominal']+=all_old;c['all_14_MES_nominal']+=all_nom;c['all_14_timeout_zero']+=all_timeout0;c['all_14_positive_CDPP']+=all_cd;c['all_14_three_conditions']+=all_nom and all_timeout0 and all_cd
  c['old_four_nominal_but_not_14_complete']+=all_old and not (all_nom and all_timeout0 and all_cd)
  c['published_summary_one']+=summary==1;c['summary_zero']+=summary==0;c['summary_missing_or_invalid']+=not summary_known
  c['summary_conflict_with_all_nominal_and_timeout0']+=summary_known and (summary==1)!=(all_nom and all_timeout0)
  c['any_missing_MES']+=any(x is None for x in m);c['any_above_nominal_MES']+=any(x is not None and x>nom for x in m);c['any_below_nominal_MES']+=any(x is not None and x<nom for x in m)
  c['any_timeout_1']+=any(x==1 for x in t);c['any_timeout_2']+=any(x==2 for x in t);c['any_timeout_unknown']+=any(x not in (0,1,2) for x in t)
  c['published_noisy_model_flag']+=k in noisy;c['published_noisy_model_flag_and_14_complete']+=k in noisy and all_nom and all_timeout0 and all_cd;c['finite_positive_long_CDPP_slope']+=sl is not None and sl>0;c['finite_long_CDPP_slope']+=sl is not None;c['finite_short_CDPP_slope']+=ss is not None
  for d,x,y,v in zip(all_d,m,cd,t):
   zc=by_duration[g][d];zc['MES_nominal']+=x==nom;zc['MES_above_nominal']+=x is not None and x>nom;zc['MES_missing']+=x is None;zc['timeout0']+=v==0;zc['timeout1']+=v==1;zc['timeout2']+=v==2;zc['timeout_missing_invalid']+=v not in (0,1,2);zc['CDPP_positive']+=y is not None and y>0
  if sl is not None:longs[g].append(sl)
  if ss is not None:shorts[g].append(ss)
  if sl is not None and all(x is not None and x>0 for x in cd[-6:]):
   # Ordinary unweighted linear regression log10(duration) -> log10(CDPP). Diagnostic only.
   xx=np.array([math.log10(duration(d)) for d in all_d[-6:]]);yy=np.log10(np.array(cd[-6:]));xx-=xx.mean();slope=float(xx@(yy-yy.mean())/(xx@xx));err[g].append(abs(slope-sl))
def stats(x):
 return {'n':len(x),'min':min(x) if x else None,'median':float(np.median(x)) if x else None,'max':max(x) if x else None,'p95':float(np.percentile(x,95)) if x else None}
out={'scope':p['scope'],'source_bytes':len(source),'source_sha256':H(source),'source_rows':len(sup),'exact_public_KIC_roster_parity':True,'noisy_list_rows':len(noisy),'noisy_list_KICs_in_public_stellar':len(noisy&set(keys)),'groups':{g:dict(v)for g,v in groups.items()},'by_duration':{g:{d:dict(v)for d,v in ds.items()}for g,ds in by_duration.items()},'long_CDPP_slope_distribution':{g:stats(v)for g,v in longs.items()},'short_CDPP_slope_distribution':{g:stats(v)for g,v in shorts.items()},'long_CDPP_slope_recomputed_abs_difference':{g:stats(v)for g,v in err.items()},'actual_window_functions_available':False,'actual_one_sigma_depth_functions_available':False,'certified_nulls':0,'protected_data_accessed':False,'targeted_outbound_requests':0,'photometry_downloads':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
