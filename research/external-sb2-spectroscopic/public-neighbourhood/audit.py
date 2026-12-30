"""Finite nominal public Gaia neighbourhood screen; no aperture, contamination or protected certification."""
import pathlib,hashlib,json,math,collections,xml.etree.ElementTree as ET,sqlite3
import numpy as np
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'REQUEST.json').read_bytes();plan=json.loads((P/'PLAN.json').read_bytes());assert H(raw)==plan['request_sha256'];req=json.loads(raw);centers=req['data']['data'];assert len(centers)==221 and req['params']['radius']==60/3600
src=(P.parent/'public-astrometry/ASTRO.csv').read_bytes();assert H(src)==plan['source_astrometry_sha256'];table=ET.fromstring(src).find('.//{*}TABLE');cols=[f.attrib['name']for f in table.findall('{*}FIELD')];rr=[dict(zip(cols,(c.text or ''for c in t.findall('{*}TD'))))for t in table.findall('.//{*}TR')];rr.sort(key=lambda r:int(r['source_id']));assert len(rr)==221 and len({int(x['source_id'])for x in rr})==221
frozen=(P.parent/'LOCAL_FROZEN_SB2_FRAME.json').read_bytes();assert H(frozen)=='b9179a6fde4cc0135fc4157742769ba2d93c9d736cbf3d688ea68588a8483977';sub={r['gaia_dr3']for r in json.loads(frozen)};orsub={i for i,r in enumerate(rr)if int(r['source_id'])in sub};assert len(orsub)==135
for i,r in enumerate(rr):assert centers[i]=={'query_ordinal':i,'ra':float(r['ra']),'dec':float(r['dec'])}
ac=(P/'ACQUISITION_FINAL.json').read_bytes();receipt=json.loads(ac);assert receipt['complete'] and len(receipt['receipts'])==7 and receipt['unique_pairs']==6525
groups=collections.defaultdict(list);seen=set();err=0.;schema=None
for r in receipt['receipts']:
 page=r['page'];b=(P/f'page{page:02}.json').read_bytes();assert H(b)==r['sha256'];x=json.loads(b);assert x['status']=='COMPLETE'and x['paging']['page']==page and x['paging']['rows']==len(x['data'])==r['rows'] and x['paging']['rowsFiltered']==6525
 fields=[f['name']for f in x['fields']];assert len(fields)==len(set(fields));assert schema is None or schema==fields;schema=fields
 for row in x['data']:
  n=row['query_ordinal'];g=row['MatchID'];assert type(n)is int and type(g)is int and 0<=n<221 and 0<g<2**63 and(n,g)not in seen;seen.add((n,g));c=centers[n];assert abs(c['ra']-row['ra'])<1e-10 and abs(c['dec']-row['dec'])<1e-10
  a,b,x,y=map(math.radians,[c['ra'],c['dec'],row['MatchRA'],row['MatchDEC']]);h=math.sin((y-b)/2)**2+math.cos(b)*math.cos(y)*math.sin((x-a)/2)**2;d=2*math.asin(math.sqrt(max(0,min(1,h))))*180/math.pi*3600
  dp=60*row['distanceArcMin'];err=max(err,abs(d-dp));assert abs(d-dp)<.01 and dp<=60.0001
  groups[n].append((g,d,row))
assert len(seen)==6525 and len(groups)==221
def finite(v):return isinstance(v,(int,float))and math.isfinite(v)
stats=collections.Counter();max_diffs=collections.defaultdict(float);ulp_max=collections.defaultdict(int);field_mismatch=collections.Counter();check_fields=[x for x in cols if x not in ('source_id','ra','dec','radial_velocity','radial_velocity_error','duplicated_source')]
for i,g in groups.items():
 src=rr[i];matches=[row for gid,d,row in g if gid==int(src['source_id'])];assert len(matches)==1;row=matches[0]
 stats['exact_host_match']+=1
 for k in ['ra','dec']+check_fields:
  v=row[{'ra':'MatchRA','dec':'MatchDEC'}.get(k,k)]
  if src[k]=='' and (v is None or v==''):stats['both_missing_field_values']+=1;continue
  assert src[k]!='' and finite(v),(k,type(v).__name__)
  d=abs(float(src[k])-v);max_diffs[k]=max(max_diffs[k],d)
  # Record all differences rather than relaxing the original strict check.
  stats['numeric_values_compared']+=1
  if d<=1e-10*max(1.,abs(float(src[k]))):stats['original_strict_numeric_match']+=1
  else:stats['original_strict_numeric_mismatch']+=1;field_mismatch[k]+=1
  f1=np.float32(float(src[k]));f2=np.float32(v)
  if np.isfinite(f1)and np.isfinite(f2):
   a1=int(f1.view(np.int32));a2=int(f2.view(np.int32));ul=abs(a1-a2) if a1*a2>=0 else abs(a1)+abs(a2)
   ulp_max[k]=max(ulp_max[k],ul);stats['numeric_values_same_binary32']+=a1==a2
 for k in ('radial_velocity','radial_velocity_error'):assert src[k]=='' and row[k] is None
 stats['both_missing_RV_fields']+=2
 assert (src['duplicated_source'] in ('1','true','True'))==bool(row['duplicated_source']);stats['matched_duplicate_flags']+=1
def summarize(which):
 c=collections.Counter();near=[];ratios=[]
 for i in sorted(which):
  selfrow=next(row for g,d,row in groups[i]if g==int(rr[i]['source_id']));hg=selfrow['phot_g_mean_flux'];assert finite(hg)and hg>0
  others=[(g,d,row)for g,d,row in groups[i]if g!=int(rr[i]['source_id'])];c['hosts']+=1;c['neighbour_rows']+=len(others);c['hosts_with_any_neighbour']+=bool(others)
  gs=[(d,row['phot_g_mean_flux']/hg if finite(row['phot_g_mean_flux'])and row['phot_g_mean_flux']>0 else None)for g,d,row in others]
  c['neighbours_missing_G_flux']+=sum(v is None for d,v in gs);c['hosts_with_missing_G_flux']+=any(v is None for d,v in gs)
  if others:near.append(min(d for g,d,row in others))
  for rad in (21,42,60):
   q=[v for d,v in gs if d<=rad];c[f'hosts_neighbour_within_{rad}arcsec']+=bool(q);c[f'neighbours_within_{rad}arcsec']+=len(q);c[f'hosts_equal_or_brighter_G_within_{rad}arcsec']+=any(v is not None and v>=1 for v in q)
  vals=[v for d,v in gs if v is not None];ratios.append(sum(vals))
 return dict(c,median_nearest_arcsec=float(np.median(near)),min_nearest_arcsec=min(near),median_sum_neighbour_to_host_G_flux_ratio=float(np.median(ratios)),max_sum_neighbour_to_host_G_flux_ratio=max(ratios))
whole=summarize(set(groups));frame=summarize(orsub)
db=sqlite3.connect(':memory:');db.executescript('create table host(i integer primary key,g integer,subset integer);create table neighbour(i integer,g integer,d real,primary key(i,g));')
db.executemany('insert into host values (?,?,?)',[(i,int(r['source_id']),int(i in orsub))for i,r in enumerate(rr)]);db.executemany('insert into neighbour values (?,?,?)',[(i,g,d)for i,rs in groups.items()for g,d,r in rs])
for condition,st in [('1',whole),('subset=1',frame)]:
 assert db.execute('select count(*) from neighbour n join host h using(i) where '+condition+' and n.g!=h.g').fetchone()[0]==st['neighbour_rows']
 for rad in (21,42,60):
  a,b=db.execute('select count(*),count(distinct i) from neighbour n join host h using(i) where '+condition+' and n.g!=h.g and n.d<=?',(rad,)).fetchone();assert a==st[f'neighbours_within_{rad}arcsec']and b==st[f'hosts_neighbour_within_{rad}arcsec']
out=dict(scope='COMPLETE_BOUNDED_PUBLIC_60ARCSEC_GAIA_NEIGHBOURHOOD_NOT_PRF_CERTIFICATION',request_sha256=H(raw),acquisition_sha256=H(ac),original_astrometry_sha256=plan["source_astrometry_sha256"],original_tap_overflow_rows_now_confirmed_by_exact_self_matches=stats['exact_host_match'],total_rows=len(seen),unique_query_centers=len(groups),complete_pages=len(receipt['receipts']),total_bytes=receipt['total_bytes'],independent_haversine_max_abs_arcsec=err,self_row_checks=dict(stats),largest_abs_numeric_self_difference_by_column=dict(max_diffs),original_strict_numeric_mismatch_by_column=dict(field_mismatch),descriptive_binary32_ulp_max_by_column=dict(ulp_max),whole_catalog=whole,frozen135=frame,independent_sqlite_parity=True,contamination_certified=False,neighbourhood_outside_60arcsec_assessed=False,protected_access=False,photometry_access=False,certified_independent_nulls=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,sort_keys=True,indent=2))
