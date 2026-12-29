"""Aggregate orbital label checks, not identity certification or validation."""
from pathlib import Path
import collections,csv,decimal,hashlib,io,json,re
p=Path(__file__).parent; p0=p.parent; base=p0.parent.parent
H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes()); D=decimal.Decimal
def pinned(f,h):
 b=f.read_bytes();assert H(b)==h;return b
def table(b):return list(csv.DictReader(io.StringIO(b.decode('utf-8-sig'))))
def num(s):
 try:q=D(s.strip());return q if q.is_finite() else None
 except (decimal.InvalidOperation,AttributeError):return None
def pos(s):
 q=num(s);return q if q is not None and q>0 else None
def exointerval(q):
 v=pos(q['Period (days)']);s=pos(q['Period (days) err'])
 return (v-s,v+s) if v is not None and s is not None and v>s else None
def nasainterval(q):
 v=pos(q['pl_orbper']);a=pos(q['pl_orbpererr1']);b=num(q['pl_orbpererr2'])
 return (v+b,v+a) if v is not None and a is not None and b is not None and b<0 and v+b>0 and q['pl_orbperlim'].strip()=='0' else None
def overlap(a,b):return max(a[0],b[0])<=min(a[1],b[1])
ratios=[D(2),D(3),D(1)/2,D(1)/3]
def tic(s):
 m=re.fullmatch(r'TIC\s+(\d+)',s.strip(),re.I)
 return int(m[1]) if m else None
surv=json.loads(pinned(p0/'PRIVATE_POSITIVE_FRAME_AFTER_BLIND_FILTER.json',plan['frozen_survivor_sha256']));assert len(surv)==811
toi=table(pinned(base/'ctoi-prospective-metadata/tois.csv',plan['exofop_sha256']))
by_event={(int(q['TIC ID']),q['TOI']):q for q in toi};assert len(by_event)==len(toi)
events=[(r['tic'],by_event[r['tic'],e[0]],e[1]) for r in surv for e in r['events']];assert len(events)==913
receipts=json.loads((p/'RECEIPTS.json').read_bytes());assert len(receipts)==2 and all(r['complete'] and r['status']==200 for r in receipts)
cc=table(pinned(p/'count.csv',receipts[0]['sha256']));assert len(cc)==1
rows=table(pinned(p/'rows.csv',receipts[1]['sha256']));assert len(rows)==int(cc[0]['n']) and len({q['pl_name'] for q in rows})==len(rows)
byhost=collections.defaultdict(list)
for q in rows:
 t=tic(q['tic_id'])
 if t is not None:byhost[t].append(q)

# Only aggregate distinct labels, and diagnostic geometry on existing public metadata.
matches=collections.defaultdict(list);eligible=set();S=collections.Counter();hostids=set()
for t,q,depth in events:
 a=exointerval(q);same=byhost[t];valid=[(v,nasainterval(v)) for v in same];complete=[(v,b) for v,b in valid if b is not None]
 direct=[v for v,b in complete if a is not None and overlap(a,b)]
 if len(direct)!=1:continue
 matches[(t,direct[0]['pl_name'])].append(q['TOI'])
 S['unique_period_rows']+=1
 if len(complete)!=len(same):S['other_orbits_missing_errors']+=1
 if q['TFOPWG Disposition'].strip() in ('CP','KP'):S['CP_KP']+=1
 eligible.add((t,q['TOI']));hostids.add(t)
assert len(eligible)==523
print(json.dumps({'unique_period_event_rows':len(eligible),'unique_NASA_event_keys':len(matches),'duplicate_NASA_key_groups':sum(len(v)>1 for v in matches.values()),'unique_period_hosts':len(hostids),'scope':'DESCRIPTION_ONLY_NO_EVENT_IDENTITY_CERTIFICATION','protected_access':False},sort_keys=True,indent=2))
