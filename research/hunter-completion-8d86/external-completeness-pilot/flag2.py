"""Anonymous exact TCE equality and descriptive period geometry on public simulated metadata."""
from pathlib import Path
from collections import Counter,defaultdict
from decimal import Decimal as D, InvalidOperation
from fractions import Fraction as F
import statistics,re,hashlib,json
p=Path(__file__).resolve().parent
plan=(p/'FLAG2_PLAN.json').read_bytes();assert hashlib.sha256(plan).hexdigest()=='b509dd0d02b80bce799b8d1f4f173709d152e92d5df260f72ddb5d9fe3377283'
pins={1:('6b9f2d8b597902aa4037b4a05d4dfd255f281f8f25f6b970e5a88fc8f0652979',47257124,146294),2:('44c6508b3367e525d522811b2d1bafe97d1ba7b77de0608ac4711be8ad52b22b',10979055,33978),3:('9e010edf24f880928ae4d7da695f087bb4797825f78144e004985e03441e24f6',6371137,19712)}
keys=['i_period','Recovered','TCE_ID','Measured_MES','r_period'];ratios=[F(1,3),F(1,2),F(1),F(2),F(3)]
def pos(s):
 try:x=D(s);return F(x) if x.is_finite() and x>0 else None
 except (InvalidOperation,ValueError):return None

def run(i):
 f=p/f'inj{i}.txt';sha,size,expected=pins[i];assert f.stat().st_size==size
 h=hashlib.sha256();
 with f.open('rb') as z:
  for b in iter(lambda:z.read(1048576),b''):h.update(b)
 assert h.hexdigest()==sha
 counts=defaultdict(Counter);err=defaultdict(list);nearest=defaultdict(Counter);ids=defaultdict(Counter);n=0
 with f.open() as z:
  hdr=None;ix=None
  for l in z:
   if l.startswith('\\') or not l.strip():continue
   if l.startswith('|'):
    if hdr is None:hdr=l.rstrip('\n');bars=[j for j,c in enumerate(hdr) if c=='|'];cols=[hdr[a+1:b].strip() for a,b in zip(bars,bars[1:])];assert len(cols)==25;ix={k:(bars[cols.index(k)]+1,bars[cols.index(k)+1]) for k in keys}
    continue
   v={k:l[a:b].strip() for k,(a,b) in ix.items()};r=v['Recovered'];assert r in ('0','1','2');n+=1;c=counts[r];c['rows']+=1
   valid=re.fullmatch(r'\d+-\d+',v['TCE_ID']) is not None
   c['valid_TCE_ID_format']+=valid
   if valid:
    # Hash for equality only; no identity stored in the output or matched across populations.
    anon=hashlib.sha256(v['TCE_ID'].encode()).digest();ids[anon][r]+=1
   m=pos(v['Measured_MES']);c['positive_measured_MES']+=m is not None
   ap=pos(v['i_period']);bp=pos(v['r_period']);c['positive_period_pair']+=ap is not None and bp is not None
   if ap is not None and bp is not None:
    x=bp/ap;e,ratio=min((abs(x-q)/q,q) for q in ratios);err[r].append(e);nearest[r][str(ratio)]+=1
 assert n==expected
 groups={}
 for r in ('0','1','2'):
  c=dict(counts[r]);xs=sorted(err[r]);c['nearest_documented_ratio_counts']=dict(nearest[r]);c['period_deviation_fraction_summary']={'n':len(xs),'median':float(statistics.median(xs)) if xs else None,'min':float(xs[0]) if xs else None,'max':float(xs[-1]) if xs else None};c['distinct_valid_TCE_ID']=sum(r in f for f in ids.values());c['rows_sharing_TCE_ID_with_other_flags']=sum(f[r] for f in ids.values() if len(f)>1 and r in f);groups[r]=c
 repeated=Counter()
 for f in ids.values():
  if sum(f.values())>1:repeated['+'.join(sorted(f))]+=1
 return {'n':n,'groups':groups,'rows_with_valid_TCE_ID':sum(sum(f.values()) for f in ids.values()),'unique_valid_TCE_ID':len(ids),'repeated_valid_TCE_ID_groups_by_flag_set':dict(repeated)}
res={'scope':'PUBLIC_SYNTHETIC_TCE_IDENTITY_BEHAVIOR_NOT_CODE_SEMANTICS_NOT_CALIBRATION','plan_sha256':hashlib.sha256(plan).hexdigest(),'groups':{f'INJ{i}':run(i) for i in pins},'flag2_interpretation':'UNRESOLVED','actual_fap':None,'protected_access':False}
print(json.dumps(res,sort_keys=True,indent=2))
