"""Event-specific historical CDPP context. Conditional proxy only."""
import bisect,collections,contextlib,csv,hashlib,io,json,math,runpy,statistics,sys,zipfile
from pathlib import Path
from fractions import Fraction as F
p=Path(__file__).parent;src=Path(sys.argv[-1]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'PRECISION_PLAN.json').read_bytes();assert H(raw)=='f18be612923fbc0788cafd311eac72c238985d0ce5c07c90aaba6d020cfc7e12';plan=json.loads(raw)
assert H(src.read_bytes())==plan['cdpp_archive_sha256'] and H((p/'replay_audit.py').read_bytes())==plan['prior_replay_script_sha256']
oldargs=sys.argv;sys.argv=oldargs[:-1]
with contextlib.redirect_stdout(io.StringIO()) as buff:ctx=runpy.run_path(str(p/'replay_audit.py'))
sys.argv=oldargs;assert H(buff.getvalue().encode())==plan['prior_replay_result_sha256'];events=ctx['events'];hulls=ctx['hulls'];prod=ctx['prod'];center_count=ctx['center_count'];parse=ctx['parse']
with zipfile.ZipFile(src) as z:
 b=z.read('delivery/REFERENCE-PRODUCT-CDPP.tsv');assert H(b)==plan['cdpp_table_sha256'];rows=list(csv.DictReader(io.StringIO(b.decode()),delimiter='\t'))
cdpp={(int(r['tic']),r['side']):r for r in rows};assert len(cdpp)==len(rows)==20000
assert all(r['source_status']=='VERIFIED_SOURCE' and r['match_status']=='TIC_SECTOR_MATCH' for r in rows)
dur=[F(x) for x in ('0.5','1','1.5','2','2.5','3','3.5','4.5','5','6','7.5','9','10.5','12.5','15')]
fields=['rrmscdpp'+f'{float(x):04.1f}'.replace('.','p') for x in dur];assert all(k in rows[0] for k in fields)
out=collections.defaultdict(collections.Counter);mins=collections.defaultdict(list);maxs=collections.defaultdict(list);need=collections.defaultdict(list)
for t,r in events:
 d=r['koi_disposition'];cp,ce,cd,depth=map(parse,(r['koi_period'],r['koi_time0bk'],r['koi_duration'],r['koi_depth']));ce-=2167
 pm,pp,em,ep=map(parse,(r['koi_period_err2'],r['koi_period_err1'],r['koi_time0bk_err2'],r['koi_time0bk_err1']))
 err=(ce+em,ce+ep,cp+pm,cp+pp) if None not in (pm,pp,em,ep) and pm<0<pp and em<0<ep and cp+pm>0 else None
 priority=err is not None and all((t,s) in hulls and center_count(*hulls[t,s],*err,True)>=3 for s in ('A','B'))
 groups=['ALL_'+d]+(['PRIORITY_'+d] if priority else [])
 for g in groups:out[g]['events']+=1
 if depth is None or depth<=0 or cd<dur[0] or cd>dur[-1]:
  for g in groups:out[g]['outside_duration_or_depth_unavailable']+=1
  continue
 j=bisect.bisect_left(dur,cd);ks=[j] if dur[j]==cd else [j-1,j]
 proxies=[]
 for side in ('A','B'):
  key=t,side;row=cdpp.get(key)
  if key not in hulls or row is None:proxies.append(None);continue
  assert row['sector']==prod[key][0] and row['hunter_file']==prod[key][1] and row['hunter_sha256']==prod[key][2]
  # The source table is matched by TIC-sector, not an exact TPS input-byte match.
  n=center_count(*hulls[key],ce,ce,cp,cp,False);v=[parse(row[fields[i]]) for i in ks]
  if any(x is None or x<=0 for x in v):proxies.append(None);continue
  val=[float(depth/x)*math.sqrt(n) for x in v];proxies.append((min(val),max(val)))
  for g in groups:
   out[g]['evaluable_'+side]+=1;out[g]['proxy_range_entirely_at_least_7p1_'+side]+=min(val)>=7.1;out[g]['proxy_range_entirely_below_7p1_'+side]+=max(val)<7.1
   mins[g,side].append(min(val));maxs[g,side].append(max(val))
 for g in groups:
  if None in proxies:out[g]['both_proxy_unavailable']+=1;continue
  out[g]['both_evaluable']+=1
  if all(hi>0 for lo,hi in proxies):need[g].append((float(depth)*7.1/min(hi for lo,hi in proxies),float(depth)*7.1/min(lo for lo,hi in proxies) if all(lo>0 for lo,hi in proxies) else None))
  out[g]['both_proxy_ranges_entirely_at_least_7p1']+=all(lo>=7.1 for lo,hi in proxies)
  out[g]['both_proxy_ranges_possible_at_least_7p1']+=all(hi>=7.1 for lo,hi in proxies)
  out[g]['at_least_one_proxy_range_entirely_below_7p1']+=any(hi<7.1 for lo,hi in proxies)
  if priority and all(hi>=7.1 for lo,hi in proxies):out[g]['priority_proxy_followup_candidate_count']+=1
summary={}
for g,c in sorted(out.items()):
 summary[g]={'counts':dict(sorted(c.items())),'median_conditional_proxy_range':{side:[statistics.median(mins[g,side]),statistics.median(maxs[g,side])] if mins[g,side] else None for side in ('A','B')},'maximum_conditional_proxy':{side:max(maxs[g,side]) if maxs[g,side] else None for side in ('A','B')},'median_depth_ppm_for_both_nominal_proxy_7p1_context':[statistics.median(x[0] for x in need[g]),statistics.median(x[1] for x in need[g] if x[1] is not None)] if need[g] and all(x[1] is not None for x in need[g]) else None}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'cdpp_table_rows':len(rows),'groups':summary,'new_photometry':0,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0},sort_keys=True,indent=2,allow_nan=False))
