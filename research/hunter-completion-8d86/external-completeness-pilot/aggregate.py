"""Public NASA injection metadata only. Never read or emit individual identities, ephemerides or photometry.
The original byte hashes are pinned; classifications are descriptive, not an external null law.
"""
from pathlib import Path
from decimal import Decimal as D, InvalidOperation
from collections import Counter,defaultdict
import hashlib,json
p=Path(__file__).resolve().parent
plan=(p/'PLAN.json').read_bytes();assert hashlib.sha256(plan).hexdigest()=='8449c861f25d7b7dc19df847c738e3ef914f932f88e38a9e3ea8757130af5979'
pins={1:('6b9f2d8b597902aa4037b4a05d4dfd255f281f8f25f6b970e5a88fc8f0652979',47257124,146294),2:('44c6508b3367e525d522811b2d1bafe97d1ba7b77de0608ac4711be8ad52b22b',10979055,33978),3:('9e010edf24f880928ae4d7da695f087bb4797825f78144e004985e03441e24f6',6371137,19712)}
keys=['i_period','N_Transit','i_depth','i_dur','EB_injection','Offset_from_source','Expected_MES','Recovered']
def num(s):
 try:x=D(s);return x if x.is_finite() else None
 except InvalidOperation:return None

def binval(x,edges,names,closed_top=False):
 if x is None or x<0:return 'INVALID_OR_MISSING'
 if x<edges[0] or (closed_top and x>edges[-1]):return 'OUTSIDE_PREDECLARED_RANGE'
 for i in range(len(edges)-1):
  if edges[i]<=x<edges[i+1] or (closed_top and i==len(edges)-2 and x==edges[i+1]):return names[i]
 return names[-1] if not closed_top else 'OUTSIDE_PREDECLARED_RANGE'
mes=lambda x:binval(x,list(map(D,['0','5','7.1','10','20'])),['0-5','5-7.1','7.1-10','10-20','20+'])
period=lambda x:binval(x,list(map(D,['0.5','1','3','12','30','100','500'])),['0.5-1','1-3','3-12','12-30','30-100','100-500'],True)
depth=lambda x:binval(x,list(map(D,['0','100','300','800','30000'])),['0-100','100-300','300-800','800-30000','30000+'])
coverage=lambda x: 'INVALID_OR_MISSING' if x is None or x<0 else '<3' if x<3 else '>=3'

def summary(counter):
 return {k:{'injected_rows':n,'documented_recovered_1':r,'documented_not_recovered_0':f,'undocumented_flag_2':u,'descriptive_fraction_bounds':[r/n,(r+u)/n] if n else None} for k,(n,r,f,u) in sorted(counter.items())}

def run(i):
 f=p/f'inj{i}.txt';sha,size,expected=pins[i];assert f.stat().st_size==size
 h=hashlib.sha256();
 with f.open('rb') as z:
  for b in iter(lambda:z.read(1048576),b''):h.update(b)
 assert h.hexdigest()==sha
 hdr=None;bars=None;ix=None;counts={k:defaultdict(lambda:[0,0,0,0]) for k in ['MES','period_days','injected_depth_ppm','effective_N_Transit','MES_by_coverage','MES_by_depth','MES_by_period','MES_by_period_depth_coverage']};n=0;recovered=0;not_recovered=0;unknown=0;invalid=Counter();whitespace=0
 with f.open() as z:
  for l in z:
   if l.startswith('\\') or not l.strip():continue
   if l.startswith('|'):
    if hdr is None:
     hdr=l.rstrip('\n');bars=[j for j,c in enumerate(hdr) if c=='|'];cols=[hdr[a+1:b].strip() for a,b in zip(bars,bars[1:])];assert len(cols)==25 and len(set(cols))==25 and all(k in cols for k in keys);ix={k:(bars[cols.index(k)]+1,bars[cols.index(k)+1]) for k in keys}
    continue
   if ix is None:raise ValueError('missing schema')
   v={k:l[a:b].strip() for k,(a,b) in ix.items()};n+=1
   # Independent token parser checks key values when there are exactly 25 tokens;
   # do not display identifiers, use only known scientific field positions.
   tok=l.split()
   if len(tok)==25:
    assert all(tok[cols.index(k)]==v[k] for k in keys);whitespace+=1
   try:r=int(v['Recovered']);eb=int(v['EB_injection']);off=int(v['Offset_from_source'])
   except ValueError:raise ValueError('invalid flag')
   assert r in (0,1,2) and (eb,off)==((0,0) if i==1 else (0,1) if i==2 else (1,0));recovered+=r==1;not_recovered+=r==0;unknown+=r==2
   m,pe,de,co=mes(num(v['Expected_MES'])),period(num(v['i_period'])),depth(num(v['i_depth'])),coverage(num(v['N_Transit']))
   for k,x in [('MES',m),('period',pe),('depth',de),('effective_count',co)]:
    if x=='INVALID_OR_MISSING':invalid[k]+=1
   groups={'MES':m,'period_days':pe,'injected_depth_ppm':de,'effective_N_Transit':co,'MES_by_coverage':m+'|'+co,'MES_by_depth':m+'|'+de,'MES_by_period':m+'|'+pe,'MES_by_period_depth_coverage':'|'.join((m,pe,de,co))}
   for k,lab in groups.items():counts[k][lab][0]+=1;counts[k][lab][1]+=r==1;counts[k][lab][2]+=r==0;counts[k][lab][3]+=r==2
 assert n==expected and recovered+not_recovered+unknown==n
 for table in counts.values():assert sum(x[0] for x in table.values())==n and sum(x[1] for x in table.values())==recovered and sum(x[2] for x in table.values())==not_recovered and sum(x[3] for x in table.values())==unknown
 return {'scope':'ARTIFICIAL_PIXEL_LEVEL_INJECTION_EVENT_ROWS_NOT_INDEPENDENT_HOSTS','sha256':sha,'bytes':size,'injected_rows':n,'documented_recovered_1':recovered,'documented_not_recovered_0':not_recovered,'undocumented_flag_2':unknown,'descriptive_recovery_fraction_bounds':[recovered/n,(recovered+unknown)/n],'independent_token_checks':whitespace,'invalid_or_missing_bin_counts':dict(invalid),'tables':{k:summary(v) for k,v in counts.items()}}
res={'scope':'NASA_DR25_PUBLIC_SYNTHETIC_INJECTION_METADATA_ONLY_NOT_FAP','plan_sha256':hashlib.sha256(plan).hexdigest(),'groups':{f'INJ{i}':run(i) for i in pins},'actual_external_sensitivity_lower':None,'actual_certified_null_prevalence_lower':None,'actual_hunter_fap':None,'protected_access':False,'protocol_change':False,'note':'N_Transit is stored fractional; classify as reported effective transit count, not distinct observed transits. Recovered flag 2 is undocumented in the table comments and KSCI-19110-001; retained unknown, no fabricated classification. No individual identity/ephemeris output.'}
print(json.dumps(res,sort_keys=True,indent=2,allow_nan=False))
