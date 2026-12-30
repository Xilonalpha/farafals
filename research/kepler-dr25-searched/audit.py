"""Public-only Kepler nominal TPS metadata. No photometry or protected access."""
import collections as C,contextlib,csv,hashlib,io,json,math,pathlib,runpy,statistics,sys
P=pathlib.Path;here=P(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(here/'PLAN.json').read_bytes();plan=json.loads(raw)
parent=here.parent/'kepler-external-null-frame/audit.py';assert H(parent.read_bytes())==plan['previous_audit_sha256']
with contextlib.redirect_stdout(io.StringIO()):prev=runpy.run_path(str(parent))
geo=prev['geo'];direct=prev['direct'];assert len(geo)==4776
def read(n,h):
 b=(here/n).read_bytes();assert H(b)==plan[h];return list(csv.DictReader(io.StringIO(b.decode())))
sc=read('STELLAR_COUNT.csv','source_stellar_count_sha256');tc=read('TCE_COUNT.csv','source_tce_count_sha256')
S=read('STELLAR_ROWS.csv','stellar_rows_sha256');T=read('TCE_ROWS.csv','tce_rows_sha256')
assert len(S)==int(sc[0]['count(*)'])==200038 and len(T)==int(tc[0]['count(*)'])==34032
def ID(s):
 assert s.isdecimal() and int(s)>0;return int(s)
st={ID(x['kepid']):x for x in S};assert len(st)==len(S) and list(st)==sorted(st)
tce=C.Counter();legit=C.Counter();rogue=C.Counter();events=set()
for x in T:
 k=ID(x['kepid']);e=k,ID(x['tce_plnt_num']);assert e not in events;events.add(e)
 tce[k]+=1
 assert x['tce_rogue_flag'] in ('0','1')
 (legit if x['tce_rogue_flag']=='0' else rogue)[k]+=1
assert len(tce)==17230 and sum(legit.values())==32534 and sum(rogue.values())==1498
mismatch=sum(int(x['ntce'])!=tce[k] for k,x in st.items());extra=len(tce.keys()-st.keys())
durations=['01p5','02p0','03p0','06p0']
def f(x):
 try:y=float(x);return y if math.isfinite(y) else None
 except (TypeError,ValueError):return None
def valid(r):
 d=f(r['dutycycle']);s=f(r['dataspan'])
 return d is not None and 0<d<=1 and s is not None and s>0
def nominal(r,h):
 return f(r['mesthres'+h])==7.1 and (f(r['rrmscdpp'+h]) or 0)>0 and valid(r)
def st_stats(x):
 return dict(count=len(x),median=statistics.median(x) if x else None,min=min(x) if x else None,max=max(x) if x else None)
def summarize(g):
 status=C.Counter();measured=C.Counter();nom=C.Counter();whole=[];depth={h:{p:[] for p in (1,3,10,12)} for h in durations}
 for t in g:
  k=ID(direct[t]['kic']);r=st.get(k)
  if r is None:status['missing_stellar']+=1;continue
  if tce[k]:status['all_TCE_present']+=1;status['legitimate_TCE_present' if legit[k] else 'rogue_only']+=1
  else:status['no_nominal_TCE_row']+=1
  if not valid(r):status['missing_or_invalid_span_duty']+=1;continue
  if r['st_quarters']=='1'*17:status['all_17_quarters_flagged']+=1
  if tce[k] or int(r['nkoi']) or int(r['nconfp']):status['label_conflict_or_reported_event']+=1;continue
  status['no_TCE_no_KOI_and_valid_span_duty']+=1
  if all(nominal(r,h) for h in durations):status['all_four_nominal_duration_thresholds']+=1
  whole.append((float(r['dataspan']),float(r['dutycycle'])))
  for h in durations:
   m=f(r['mesthres'+h]);c=f(r['rrmscdpp'+h])
   if m is None or c is None or m<=0 or c<=0:measured[h,'missing_or_invalid']+=1;continue
   measured[h,'measured']+=1
   if m!=7.1:measured[h,'not_nominal']+=1;continue
   nom[h]+=1
   for p in (1,3,10,12):
    n=float(r['dataspan'])*float(r['dutycycle'])/p
    if n>=3:depth[h][p].append(m*c/math.sqrt(n))
 return dict(hosts=len(g),status=dict(status),duration_fields={h:dict(measured=measured[h,'measured'],missing_or_invalid=measured[h,'missing_or_invalid'],not_nominal=measured[h,'not_nominal'],exact_nominal=nom[h]) for h in durations},valid_no_event_span_days=st_stats([x[0] for x in whole]),valid_no_event_duty=st_stats([x[1] for x in whole]),ideal_equal_SES_depth_ppm={h:{str(p):{**st_stats(v),'le_50':sum(x<=50 for x in v),'le_80':sum(x<=80 for x in v),'le_120':sum(x<=120 for x in v),'le_300':sum(x<=300 for x in v),'le_800':sum(x<=800 for x in v)} for p,v in z.items()} for h,z in depth.items()})
early=set(range(1,55));late=set(range(55,101));paper={14,15,16,26}
def join(A,B):return [t for t,g in geo.items() if any(v[0] in A for v in g) and any(v[0] in B for v in g)]
allhosts=join(early,late);paperhosts=join(paper,late)
assert len(allhosts)==1792 and len(paperhosts)==433
out=dict(scope=plan['scope'],plan_sha256=H(raw),stellar_rows=len(S),TCE_rows=len(T),TCE_hosts=len(tce),legitimate_TCE_rows=sum(legit.values()),rogue_TCE_rows=sum(rogue.values()),stellar_ntce_mismatch_count=mismatch,TCE_hosts_absent_stellar_table=extra,stellar_valid_span_duty_count=sum(valid(r) for r in S),stellar_all_four_nominal_count=sum(all(nominal(r,h) for h in durations) for r in S),all_early_late=summarize(allhosts),paper_to_late=summarize(paperhosts),actual_Kepler_window_functions_loaded=0,actual_TESS_FITS_loaded=0,protected_access=False,certified_nulls=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
