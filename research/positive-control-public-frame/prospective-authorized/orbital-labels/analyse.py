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
counts=collections.Counter();strata=collections.defaultdict(collections.Counter);host_status=collections.defaultdict(collections.Counter)
for t,q,depth in events:
 c=collections.Counter(events=1)
 if pos(q['Epoch (BJD)']) is not None:c['exo_epoch_available']+=1
 if pos(q['Epoch (BJD) err']) is not None:c['exo_epoch_error_available']+=1
 if pos(q['Duration (hours) err']) is not None:c['exo_duration_error_available']+=1
 if pos(q['Depth (ppm) err']) is not None:c['exo_depth_error_available']+=1
 a=exointerval(q);c['exo_period_uncertainty_available']+=int(a is not None)
 same=byhost[t];c['nasa_exact_host_available']+=int(bool(same));c['nasa_exact_host_multiple_planets']+=int(len(same)>1)
 valid=[(v,nasainterval(v)) for v in same];complete=[(v,b) for v,b in valid if b is not None]
 c['nasa_any_period_uncertainty_available']+=int(bool(complete))
 direct=[];harm=[]
 if a is None or not complete:c['period_comparison_unavailable']+=1
 else:
  direct=[v for v,b in complete if overlap(a,b)]
  # use exact rational via multiplying both sides, avoiding rounded inverse bounds.
  harm=[v for v,b in complete if any(overlap((a[0]*i,a[1]*i),b) or overlap(a,(b[0]*i,b[1]*i)) for i in [2,3])]
  c['direct_unique']+=int(len(direct)==1);c['direct_multiple']+=int(len(direct)>1);c['no_direct_harmonic_only']+=int(not direct and bool(harm));c['no_direct_no_harmonic']+=int(not direct and not harm)
  c['direct_unique_other_host_orbits_without_reported_error']+=int(len(direct)==1 and len(complete)!=len(same))
  c['direct_unique_with_harmonic_alternatives']+=int(len(direct)==1 and any(v['pl_name']!=direct[0]['pl_name'] for v in harm))
  if len(direct)==1:
   d=direct[0];c['unique_nasa_time_reference_explicit_BJD_TDB']+=int(d['pl_tsystemref'].strip().upper().replace('-','_').replace(' ','_')=='BJD_TDB')
   c['unique_nasa_epoch_uncertainties_available']+=int(pos(d['pl_tranmid']) is not None and pos(d['pl_tranmiderr1']) is not None and num(d['pl_tranmiderr2']) is not None and num(d['pl_tranmiderr2'])<0 and d['pl_tranmidlim'].strip()=='0')
   c['unique_nasa_ttv_flag_yes']+=int(d['ttv_flag'].strip()=='1')
 counts.update(c);strata[depth].update(c);host_status[t].update(c)
assert sum(counts[k] for k in ['period_comparison_unavailable','direct_unique','direct_multiple','no_direct_harmonic_only','no_direct_no_harmonic'])==913
result={'scope':plan['scope'],'plan_sha256':H((p/'PLAN.json').read_bytes()),'public_nasa_rows':len(rows),'public_exofop_rows':len(toi),'prospective_hosts':len(surv),'events':dict(counts),'by_depth':{k:dict(v) for k,v in sorted(strata.items())},'hosts_all_direct_unique':sum(v['events']==v['direct_unique'] for v in host_status.values()),'hosts_at_least_one_direct_unique':sum(v['direct_unique']>0 for v in host_status.values()),'exo_epoch_timescale_explicit_BJD_TDB':0,'phase_certified':0,'scientifically_qualified':0,'protected_access':False,'photometry_downloads':0,'protocol_changed':False,'FAP':None}
print(json.dumps(result,sort_keys=True,indent=2))
