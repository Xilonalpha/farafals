"""Private reference alias joins, public complete KOI adjudication, aggregate-only output."""
import collections,csv,gzip,hashlib,io,json,re,sys
from pathlib import Path
p=Path(__file__).parent;src=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'KOI_PLAN.json').read_bytes();assert H(raw)=='0ec21eb89f1e257e84d53524a5b7928387d9916749a625a0e929b252e50ab0e5'
plan=json.loads(raw);previous=(p/'PLAN.json').read_bytes();assert H(previous)==plan['sources']['prior_public_alias_plan'];prior=json.loads(previous)
assert H(src.read_bytes())==prior['reference_sha256']
def num(s):
 assert re.fullmatch('[1-9][0-9]*',s);return int(s)
ref=[]; allTICs=set()
for line in src.open():
 x=json.loads(line);assert x['partition']=='REFERENCE'
 ids={num(a['identifier']) for a in x['aliases'] if a['namespace']=='TIC' and a['relation']=='IDENTITY'}
 maybe={num(a['identifier']) for a in x['aliases'] if a['namespace']=='TIC' and a['relation']=='POSSIBLE'}
 old={num(a['identifier']) for a in x['aliases'] if a['namespace']=='KIC'}
 assert len(ids)==1;ref.append((next(iter(ids)),maybe,old));allTICs.update(ids|maybe)
assert len(ref)==len(set(r[0] for r in ref))==10000
maps={};catalog_counts={}
for spec,col in zip(prior['sources'],['kic','epic']):
 file=p/Path(spec['url']).name;assert H(file.read_bytes())==spec['sha256']
 direct=collections.defaultdict(list);n=0
 with gzip.open(file,'rt',encoding='utf-8',newline='') as f:
  for row in csv.DictReader(f):
   n+=1
   if row['tid'] and num(row['tid']) in allTICs:direct[num(row['tid'])].append(row)
 assert n==spec['expected_rows'];maps[col]=direct
 fields=('koi','kepler') if col=='kic' else ('k2','campaign')
 catalog_counts[col]={f+'_'+'nonempty':sum(bool(row[f].strip()) for rr in direct.values() for row in rr) for f in fields}
count=(p/'KOI_COUNT.csv').read_bytes();rows=(p/'KOI_ROWS.csv').read_bytes()
assert H(count)==plan['sources']['count_sha256'] and H(rows)==plan['sources']['rows_sha256']
c=list(csv.DictReader(io.StringIO(count.decode())));assert len(c)==1
records=list(csv.DictReader(io.StringIO(rows.decode())));assert int(c[0]['n'])==len(records)==plan['sources']['expected_rows']==len(set(r['kepoi_name'] for r in records))
byK=collections.defaultdict(list)
for r in records:
 k=num(r['kepid']);byK[k].append(r)
flags=['koi_fpflag_nt','koi_fpflag_ss','koi_fpflag_co','koi_fpflag_ec']
assert all(None not in r and all(v is not None for v in r.values()) for r in records)
source_invalid_flags={f:dict(collections.Counter(r[f] for r in records if r[f] not in ('0','1',''))) for f in flags}
# Published flags outside the declared binary domain remain UNKNOWN, never coerced to true/false.
def summaries(candidates):
 refs=set();eventdict={};disp_hosts=collections.defaultdict(set);report=collections.Counter();flag_hosts=collections.defaultdict(set);flag_events=collections.Counter();unknown_flag_events=collections.Counter();matched_KIC=set()
 for primary,kids in candidates:
  for k in kids:
   rr=byK.get(k,[])
   if rr:refs.add(primary);matched_KIC.add(k)
   for r in rr:
    eventdict[r['kepoi_name']]=r;disp_hosts[r['koi_disposition'] or 'UNKNOWN'].add(primary)
    for f in flags:
     if r[f]=='1':flag_hosts[f].add(primary)
 for r in eventdict.values():
  report[(r['koi_disposition'] or 'UNKNOWN',r['koi_pdisposition'] or 'UNKNOWN')]+=1
  for f in flags:
   flag_events[f]+=r[f]=='1';unknown_flag_events[f]+=r[f] not in ('0','1')
 return {'candidate_hosts':len(candidates),'unique_candidate_KICs':len({k for _,ks in candidates for k in ks}),'reference_targets_with_KOI':len(refs),'unique_KIC_hosts_with_KOI':len(matched_KIC),'distinct_KOI_events':len(eventdict),'disposition_target_counts_nonexclusive':{k:len(v) for k,v in sorted(disp_hosts.items())},'event_disposition_pair_counts':{' / '.join(k):v for k,v in sorted(report.items())},'false_positive_flagged_event_counts_nonexclusive':dict(sorted(flag_events.items())),'unavailable_or_invalid_flag_event_counts':dict(sorted(unknown_flag_events.items())),'false_positive_flagged_target_counts_nonexclusive':{f:len(flag_hosts[f]) for f in flags},'confirmed_and_false_positive_target_overlap':len(disp_hosts['CONFIRMED']&disp_hosts['FALSE POSITIVE']),'candidate_and_false_positive_target_overlap':len(disp_hosts['CANDIDATE']&disp_hosts['FALSE POSITIVE'])}
def classes():
 out=collections.defaultdict(list)
 for tid,maybe,old in ref:
  direct={num(r['kic']) for r in maps['kic'][tid]};aliases={num(r['kic']) for a in maybe for r in maps['kic'][a]}
  for scope,ids in [('all_candidate_aliases',old|direct|aliases),('public_primary_and_possible_alias',direct|aliases),('public_and_existing_agreement',old&direct),('existing_only',old-(direct|aliases)),('new_public_only',(direct|aliases)-old)]:
   if ids:out[scope].append((tid,ids))
 return {scope:summaries(candidates) for scope,candidates in out.items()}
mast=p.parent/'MAST_GAIA_RESULT.json';assert H(mast.read_bytes())=='e75a4c148a545d741ebaed3cc34058edb252f5febdae2b35280e2f7691069bb1';m=json.loads(mast.read_text())['cases'];api=[]
for tic,sha in plan['sources']['public_exofop_API_cases'].items():
 b=(p/('TIC'+tic+'.json')).read_bytes();assert H(b)==sha
 x=json.loads(b);assert x['status']=='OK' and x['num']==1 and x['TIC']==tic
 for c in ('GaiaDR2','GaiaDR3'):num(x[c])
 parity=None
 if tic in m:parity=(x['GaiaDR2']==str(m[tic]['TIC_DR2_source_id']) and x['GaiaDR3']==str(m[tic]['DR3_bridge_candidate_id']))
 api.append({'public_TIC':tic,'body_sha256':sha,'DR2_DR3_strings_exact_integer':True,'previous_MAST_candidate_bridge_matches':parity})
assert sum(x['previous_MAST_candidate_bridge_matches'] is True for x in api)==2
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'source_KOI_total':len(records),'source_KOI_unique_KICs':len(byK),'source_invalid_binary_flag_values':source_invalid_flags,'public_alias_field_counts':catalog_counts,'local_reference_adjudication':classes(),'public_API_crosscheck':api,'protected_access':False,'external_private_ID_requests':0,'new_photometry':0,'new_certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2,allow_nan=False))
