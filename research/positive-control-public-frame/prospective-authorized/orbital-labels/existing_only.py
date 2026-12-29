import collections,csv,decimal,hashlib,io,json,re
from pathlib import Path
p=Path(__file__).parent;base=p.parent.parent.parent;H=lambda b:hashlib.sha256(b).hexdigest();D=decimal.Decimal;plan=json.loads((p/'EXISTING_ONLY_PLAN.json').read_bytes())
def pinned(f,h):
 b=f.read_bytes();assert H(b)==h;return b
def table(b):return list(csv.DictReader(io.StringIO(b.decode('utf-8-sig'))))
def pos(s):
 try:q=D(s.strip());return q if q.is_finite() and q>0 else None
 except (decimal.InvalidOperation,AttributeError):return None
surv=json.loads(pinned(p.parent/'PRIVATE_POSITIVE_FRAME_AFTER_BLIND_FILTER.json',plan['survivor_sha256']));assert len(surv)==811
toi=table(pinned(base/'ctoi-prospective-metadata/tois.csv',plan['toi_sha256']));assert len(toi)==8198
ps=table(pinned(base/'public-precision-frame/catalogue-raw/pscomppars-rows.csv',plan['ps_sha256']));assert len(ps)==6488
by_event={(int(q['TIC ID']),q['TOI']):q for q in toi};assert len(by_event)==len(toi)
host=collections.Counter()
for q in ps:
 m=re.fullmatch(r'TIC\s+(\d+)',q['tic_id'].strip(),re.I)
 if m and q['tran_flag'].strip()=='1':host[int(m[1])]+=1
strata=collections.defaultdict(collections.Counter);total=collections.Counter();host_counts=collections.Counter()
for r in surv:
 t=r['tic'];a={x['detector'][0] for x in r['A_options']};b={x['detector'][0] for x in r['B_options']}
 assert a and b and host[t]>0
 host_counts['hosts']+=1;host_counts['multiple_NASA_transiting_planets']+=int(host[t]>1);host_counts['multiple_frozen_TOI_events']+=int(len(r['events'])>1)
 for e in r['events']:
  q=by_event[t,e[0]];c=collections.Counter(events=1)
  for kind,column in [('period','Period (days) err'),('epoch','Epoch (BJD) err'),('duration','Duration (hours) err'),('depth','Depth (ppm) err')]:
   c[kind+'_error_positive']+=int(pos(q[column]) is not None)
  c['epoch_positive']+=int(pos(q['Epoch (BJD)']) is not None)
  c['all_four_positive_errors']+=int(all(c[k+'_error_positive'] for k in ('period','epoch','duration','depth')))
  c['NASA_multiple_transiting_planets']+=int(host[t]>1)
  # Conservative parser: only unambiguous integer list, no implicit ranges.
  raw=q['Sectors'].strip()
  if raw and re.fullmatch(r'[0-9]+(?:\s*[,;]\s*[0-9]+)*',raw):
   s={int(x) for x in re.split(r'\s*[,;]\s*',raw)};c['sector_list_parseable']+=1;c['declared_sector_intersects_A']+=int(bool(s&a));c['declared_sector_intersects_B']+=int(bool(s&b));c['declared_sector_intersects_both']+=int(bool(s&a) and bool(s&b))
  else:c['sector_list_unresolved']+=1
  total.update(c);strata[e[1]].update(c)
assert total['events']==913
print(json.dumps({'scope':plan['scope'],'plan_sha256':H((p/'EXISTING_ONLY_PLAN.json').read_bytes()),'hosts':dict(host_counts),'events':dict(total),'by_depth':{k:dict(v) for k,v in sorted(strata.items())},'archived_NASA_orbital_parameters_available':False,'event_level_orbital_associations_certified':0,'scientific_eligible_hosts':0,'protected_access':False,'photometry_downloads':0,'new_catalogue_requests_in_this_analysis':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
