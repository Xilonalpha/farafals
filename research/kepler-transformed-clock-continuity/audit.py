import csv,json,hashlib,math,collections,pathlib,decimal,fractions,itertools
here=pathlib.Path(__file__).resolve().parent
plan=json.loads((here/'PLAN.json').read_bytes())
D=decimal.Decimal; F=fractions.Fraction
def pin(p,s):
 b=p.read_bytes();assert hashlib.sha256(b).hexdigest()==s;return b
src=here.parent
sp=src/'kepler-simulated-alarm-public'
p=json.loads(pin(sp/'PLAN.json',plan['source_simulated_plan_sha']))
star={int(x['kepid']):x for x in csv.DictReader(pin(src/'kepler-dr25-searched/STELLAR_ROWS.csv',plan['source_stellar_sha']).decode().splitlines())}
def valid(x):
 try:
  z=D(x); return z if z.is_finite() else None
 except decimal.InvalidOperation:return None
def geometry(vals):
 a,b,c=map(valid,vals)
 return (a,b,c/D(24)) if a is not None and a>0 and b is not None and c is not None and c>0 else None
nom=collections.defaultdict(list); excluded=0
for r in csv.DictReader(pin(src/'kepler-dr25-searched/TCE_ROWS.csv',plan['source_nominal_tce_sha']).decode().splitlines()):
 if r['tce_rogue_flag']!='0':excluded+=1;continue
 nom[int(r['kepid'])].append(geometry([r['tce_period'],r['tce_time0bk'],r['tce_duration']]))
def test(a,b,span,k,phase):
 if a[0]>b[0]:a,b=b,a
 ps,es,ds=a;pl,el,dl=b
 n=int(span/pl);w=min(ds,dl)/2
 if n<2:return False,False
 delta=pl-k*ps
 match=abs(n*delta)<=w
 if phase:
  q=(el-es)/ps
  e=el-es-D(round(q))*ps
  v=max(abs(e),abs(e+n*delta))<=w
 else:v=False
 return match,match and v
def oracle(a,b,span,k,phase):
 a,b=sorted([tuple(map(F,a)),tuple(map(F,b))],key=lambda x:x[0]);span=F(span)
 ps,es,ds=a;pl,el,dl=b;n=span//pl;w=min(ds,dl)/2
 if n<2:return False,False
 delta=pl-k*ps;m=abs(n*delta)<=w
 if not phase:return m,False
 e=el-es-round((el-es)/ps)*ps
 return m,m and (abs(e)<=w and abs(e+n*delta)<=w)
out={};comparisons=0
for name,info in p['run_files'].items():
 ls=pin(sp/(name+'.txt'),info['table_sha']).decode().splitlines();i=next(i for i,l in enumerate(ls) if l.startswith('|'));h=ls[i];cols=h.strip('|').split('|');cols=[x.strip()for x in cols]; units=ls[i+2];assert '(BKJD)' in units and '(hrs)' in units
 counts=collections.Counter();hostsets=collections.defaultdict(set);label=collections.defaultdict(collections.Counter)
 for line in ls[i+4:]:
  if not line.strip():continue
  r=dict(zip(cols,line.split()));kic=int(r['KIC']);counts['released_metadata_events']+=1
  if kic not in nom:continue
  counts['with_nominal_nonrogue_TCE_host']+=1;hostsets['with_nominal_nonrogue_TCE_host'].add(kic)
  g=geometry([r['period'],r['epoch'],r['duration']]);span=valid(star[kic]['dataspan']) if kic in star else None
  if g is None or span is None or span<=0 or not any(a is not None for a in nom[kic]):
   counts['geometry_unavailable']+=1;continue
  counts['eligible_events']+=1;hostsets['eligible_events'].add(kic);label[r['Disp']]['eligible_events']+=1
  mm=set();pp=set()
  for a in nom[kic]:
   if a is None:continue
   for q in (1,2,3):
    x=test(a,g,span,q,name=='inv'); y=oracle(a,g,span,q,name=='inv');assert x==y;comparisons+=1
    if x[0]:mm.add(q)
    if x[1]:pp.add(q)
  if mm:
   counts['period_continuity_any']+=1;hostsets['period_continuity_any'].add(kic);label[r['Disp']]['period_continuity_any']+=1
  for q in mm:counts[f'period_ratio_{q}']+=1;hostsets[f'period_ratio_{q}'].add(kic)
  if pp:counts['phase_continuity_any']+=1;hostsets['phase_continuity_any'].add(kic);label[r['Disp']]['phase_continuity_any']+=1
  for q in pp:counts[f'phase_ratio_{q}']+=1;hostsets[f'phase_ratio_{q}'].add(kic)
 out[name]={'counts':dict(counts),'distinct_hosts':{k:len(v)for k,v in hostsets.items()},'labels':label,'phase_comparable':name=='inv'}
print(json.dumps({'scope':plan['scope'],'nominal_nonrogue_hosts':len(nom),'nominal_rogue_events_excluded':excluded,'exact_rational_oracle_pair_ratios':comparisons,'runs':out,'calibration':None,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'photometry_downloads':0},sort_keys=True,indent=2))
