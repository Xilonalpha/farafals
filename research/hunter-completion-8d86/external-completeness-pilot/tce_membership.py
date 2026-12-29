"""Exact group-specific public synthetic TCE membership, aggregate output only."""
from pathlib import Path
from collections import Counter,defaultdict
import re,hashlib,json
p=Path(__file__).resolve().parent
plan=(p/'FLAG2_PLAN.json').read_bytes();assert hashlib.sha256(plan).hexdigest()=='b509dd0d02b80bce799b8d1f4f173709d152e92d5df260f72ddb5d9fe3377283'
P={1:('6b9f2d8b597902aa4037b4a05d4dfd255f281f8f25f6b970e5a88fc8f0652979',47257124,146294),2:('44c6508b3367e525d522811b2d1bafe97d1ba7b77de0608ac4711be8ad52b22b',10979055,33978),3:('9e010edf24f880928ae4d7da695f087bb4797825f78144e004985e03441e24f6',6371137,19712)}
T={1:('e0d6d05b36a4180c7bc1b69d6d1a1feab95b02f26ed66d6fe89b8aa631e63e3f',10077066),2:('47c66c012bb13750da6746e8a5f672f37336a1ce327cca0c39c9edef5bd6aae1',4160704),3:('e32e3ca4fa1a95fbd5652f0ec88c740b6b5f936316c15298dbe909f424f32ab8',2324310)}
def rows(f,sha,size,keys):
 assert f.stat().st_size==size
 h=hashlib.sha256();
 with f.open('rb') as z:
  for b in iter(lambda:z.read(1048576),b''):h.update(b)
 assert h.hexdigest()==sha
 with f.open() as z:
  hdr=None;ix=None
  for l in z:
   if l.startswith('\\') or not l.strip():continue
   if l.startswith('|'):
    if hdr is None:hdr=l.rstrip('\n');bars=[j for j,c in enumerate(hdr) if c=='|'];cols=[hdr[a+1:b].strip() for a,b in zip(bars,bars[1:])];assert len(cols)==len(set(cols)) and all(k in cols for k in keys);ix={k:(bars[cols.index(k)]+1,bars[cols.index(k)+1]) for k in keys}
    continue
   v={k:l[a:b].strip() for k,(a,b) in ix.items()};yield v

def idhash(x):
 if not re.fullmatch(r'\d+-\d+',x):return None
 # Equality of public synthetic TCE identifiers only, never actual target matching.
 return hashlib.sha256(x.encode()).digest()
result={'scope':'EXACT_PUBLIC_SYNTHETIC_TCE_MEMBERSHIP_NOT_FLAG_SEMANTICS_NOT_NULL','plan_sha256':hashlib.sha256(plan).hexdigest(),'groups':{},'protected_access':False,'actual_fap':None}
seen={}
for i in P:
 h,s,expected=P[i];pids=defaultdict(Counter);n=0;bad=Counter()
 for r in rows(p/f'inj{i}.txt',h,s,['TCE_ID','Recovered']):
  n+=1;flag=r['Recovered'];assert flag in ('0','1','2');key=idhash(r['TCE_ID'])
  if key is not None:pids[key][flag]+=1
  else:bad[flag]+=1
 assert n==expected
 h,s=T[i];tids={};dup=0;tr=0;disp=Counter()
 for r in rows(p/f'inj{i}_simulated_tces.txt',h,s,['TCE_ID','Disp']):
  tr+=1;key=idhash(r['TCE_ID']);assert key is not None
  d=r['Disp'];disp[d]+=1
  if key in tids:dup+=1;assert tids[key]==d
  tids[key]=d
 flags={}
 for flag in ('0','1','2'):
  keys=[key for key,fc in pids.items() if flag in fc];match=[key for key in keys if key in tids];flags[flag]={'valid_unique_TCE_ID':len(keys),'match_unique_catalogue':len(match),'missing_unique_catalogue':len(keys)-len(match),'matched_event_rows':sum(pids[k][flag] for k in match),'dispositions_of_unique_matches':dict(Counter(tids[k] for k in match)),'invalid_or_absent_TCE_ID_rows':bad[flag]}
 seen[i]=set(tids)
 result['groups'][f'INJ{i}']={'metadata_sha256':h,'metadata_bytes':s,'catalogue_rows':tr,'unique_catalogue':len(tids),'duplicate_catalogue_rows':dup,'catalogue_dispositions':dict(disp),'TCE_ID_union_plti':len(pids),'catalogue_not_in_plti':len(set(tids)-set(pids)),'plti_not_in_catalogue':len(set(pids)-set(tids)),'flags':flags}
result['catalogue_cross_group_shared_IDs']={f'{a}-{b}':len(seen[a]&seen[b]) for a in seen for b in seen if a<b};result['total_distinct_simulated_TCEs']=len(set().union(*seen.values()))
print(json.dumps(result,sort_keys=True,indent=2))
