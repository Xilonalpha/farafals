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

plan=(p/'HOST_AGGREGATE_PLAN.json').read_bytes()
assert hashlib.sha256(plan).hexdigest()=="ff3ba4020e2775b6d968a519b322575919e15001d2a94279f6a87b1062195c67"
def host(x):
 assert re.fullmatch(r"[0-9]+",x)
 return hashlib.sha256(str(int(x)).encode()).digest()
def tid(s):
 if not re.fullmatch(r"[0-9]+-[0-9]+",s):return None
 a,b=s.split("-")
 return (host(a),int(b))
out={"scope":"PUBLIC_ARTIFICIAL_KEPLER_SOURCE_LEVEL_DESCRIPTIVE_NOT_HUNTER_CALIBRATION","plan_sha256":hashlib.sha256(plan).hexdigest(),"protected_access":False,"actual_hunter_fap":None,"groups":{}}
hosts={}
for i,(h,s,nrows) in P.items():
 h2,s2=T[i]; tces={}; tr=0
 for r in rows(p/f"inj{i}_simulated_tces.txt",h2,s2,["KIC","TCE_ID","Disp"]):
  key=tid(r["TCE_ID"]); assert key is not None and key[0]==host(r["KIC"])
  assert key not in tces and r["Disp"] in ("PC","FP")
  tces[key]=r["Disp"];tr+=1
 tally=defaultdict(Counter); allkeys=set();n=0; row_counts=Counter()
 for r in rows(p/f"inj{i}.txt",h,s,["KIC_ID","TCE_ID","Recovered"]):
  k=host(r["KIC_ID"]);f=r["Recovered"];assert f in ("0","1","2");key=tid(r["TCE_ID"]);n+=1
  c=tally[k];c["rows"]+=1;c["flag"+f]+=1
  row_counts["flag"+f]+=1
  if key is not None:
   assert key[0]==k and key in tces and f in ("1","2")
   allkeys.add(key); d=tces[key];c["associated"]+=1;c[d]+=1;c[d+"_flag"+f]+=1
   row_counts[d+"_flag"+f]+=1
  else:assert f=="0"
 assert n==nrows and allkeys==set(tces)
 nc=len(tally); counts=Counter()
 for c in tally.values():
  counts["any_documented_flag1"]+=c["flag1"]>0
  counts["any_undocumented_flag2"]+=c["flag2"]>0
  counts["associated_flag2_only"]+=(c["flag1"]==0 and c["flag2"]>0)
  counts["no_associated_TCE"]+=c["associated"]==0
  counts["any_associated_TCE"]+=c["associated"]>0
  counts["any_PC"]+=c["PC"]>0
  counts["any_PC_flag1"]+=c["PC_flag1"]>0
  counts["any_FP"]+=c["FP"]>0
  counts["mixed_PC_FP"]+=c["PC"]>0 and c["FP"]>0
  counts["associated_only_FP"]+=c["PC"]==0 and c["FP"]>0
 assert counts["no_associated_TCE"]+counts["any_associated_TCE"]==nc
 assert counts["any_documented_flag1"]+counts["associated_flag2_only"]==counts["any_associated_TCE"]
 assert counts["any_PC"]+counts["associated_only_FP"]==counts["any_associated_TCE"]
 assert sum(c["rows"] for c in tally.values())==n
 hosts[i]=set(tally)
 out["groups"][f"INJ{i}"]={"event_rows":n,"distinct_source_keys":nc,"simulated_TCEs":tr,"events_per_source":dict(sorted(Counter(c["rows"] for c in tally.values()).items())),"source_counts":dict(counts),"event_counts":dict(row_counts),"descriptive_fraction_any_PC":counts["any_PC"]/nc,"descriptive_fraction_any_associated":counts["any_associated_TCE"]/nc}
out["cross_group_shared_source_keys"]={f"{a}-{b}":len(hosts[a]&hosts[b]) for a in hosts for b in hosts if a<b}
out["distinct_source_keys_union_not_independent"]=len(set.union(*hosts.values()))
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
