import collections,csv,hashlib,json,math,pathlib,sqlite3,sys
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={'protocol.json':'805a6e5261176a2c392cefa218172112a48333f3c7f43a2029d3134c3bf1c55e','final_results.json':'bccd48f3ce10985f7c1c428963df02ab990e3fcebf17fdb1f56ceb5ba2f22ff8','period_strata.csv':'e2008262b8c1ae6a2daa6b272d61c3fa2c73c59ef2fc69f22d98f451e3424db7','null_protocol.json':'fbe9cddcacfac4202bda88ba6bc2129cae5c8b677ba7115557e4383305b7a018','null_audit.csv':'021a04c8d6c4d1403f86fc02b113b82db8602eb041bb0edc2892cb19d7ca8bab','per_surrogate.csv':'b757c64b21e13d6231764178d662a5c2fddf05cea6b56c7d5049d511648efc29','generator.py':'15faf21f2c2c847b65c2b3a7d46625b91c5be6736772f98fe69afd11bddf420c'}
def read(name):
 b=(P/name).read_bytes();assert H(b)==pins[name];return b
f=json.loads(read('protocol.json'));j=json.loads(read('final_results.json'));n=json.loads(read('null_protocol.json'));assert j['frozen_protocol_sha256']==pins['protocol.json'];assert f['frozen_data_hashes']['results/development_surrogate_null/per_surrogate_null.csv']==pins['per_surrogate.csv']
assert f['frozen_sources_hashes']['revision/25_development_surrogate_null_calibration.py']==pins['generator.py'];read('generator.py')
scores=f['main_thresholds'];assert scores==j['scores_frozen']
rr=list(csv.DictReader(read('per_surrogate.csv').decode().splitlines()));assert len(rr)==432
host=lambda s:int(s.removeprefix('TIC_'))
groups={'calibration':set(map(host,n['calibration_null_tic_set'])),'internal_development_audit':set(map(host,n['internal_audit_tic_set']))}
assert len(groups['calibration'])==24 and len(groups['internal_development_audit'])==12 and not set.intersection(*groups.values())
hold=set(map(host,f['locked_holdout_tics']));assert len(hold)==18 and not hold&set.union(*groups.values())
by=collections.defaultdict(list);keys=set();err=0.
for r in rr:
 t=host(r['tic_id']);gid=r['development_split'];assert t in groups[gid];k=(t,int(r['block_cadences']),int(r['draw']));assert k not in keys;keys.add(k)
 assert r['no_original_period_label_used']=='True'
 x=math.log1p(float(r['best_BLS_power_white_noise_proxy']));assert abs(x-float(r['raw_log_power']))<1e-12
 ev=x*math.sqrt(min(int(r['positive_local_events']),4)/4)*math.sqrt(1-float(r['TGLC_nonzero_fraction']))*math.sqrt(max(0,min(1,float(r['same_period_event_removal_power_ratio'] or 0.))))
 err=max(err,abs(ev-float(r['multievent_evidence'])));assert abs(ev-float(r['multievent_evidence']))<1e-12
 by[t].append(r)
assert all(len(v)==12 and len({r['original_cleaned_curve_sha256']for r in v})==1 and len({r['surrogate_seed']for r in v})==12 and {(int(r['block_cadences']),int(r['draw']))for r in v}=={(b,d)for b in (24,48,96)for d in range(4)} for v in by.values())
assert len({v[0]['original_cleaned_curve_sha256']for v in by.values()})==36
for k,thr in scores.items():
 v=[float(r[k])for t in groups['calibration']for r in by[t]]
 assert float(np.quantile(v,.95,method='higher'))==thr
 assert sorted(v)[math.ceil(.95*(len(v)-1))]==thr
orig={(r['source_split'],r['score_name']):r for r in csv.DictReader(read('null_audit.csv').decode().splitlines())};out={};db=sqlite3.connect(':memory:');db.execute('create table draws(t integer,split text,block integer,d integer,raw integer,ev integer,primary key(t,block,d))')
for t,rows in by.items():
 for r in rows:db.execute('insert into draws values (?,?,?,?,?,?)',(t,r['development_split'],int(r['block_cadences']),int(r['draw']),int(float(r['raw_log_power'])>scores['raw_log_power']),int(float(r['multievent_evidence'])>scores['multievent_evidence'])))
for gid,hosts in groups.items():
 q={};both=collections.Counter()
 for t in hosts:
  for r in by[t]:
   a=float(r['raw_log_power'])>scores['raw_log_power'];b=float(r['multievent_evidence'])>scores['multievent_evidence'];both[f'{int(a)}{int(b)}']+=1
 for k in scores:
  h=[sum(float(r[k])>scores[k]for r in by[t])for t in sorted(hosts)]
  col='raw'if k=='raw_log_power'else 'ev'
  sql=[v[1]for v in db.execute(f'select t,sum({col}) from draws where split=? group by t order by t',(gid,))];assert sql==h and sum(h)==int(orig[gid,k]['n_surrogate_exceedances'])
  block={str(b):sum(float(r[k])>scores[k]for t in hosts for r in by[t]if int(r['block_cadences'])==b)for b in (24,48,96)}
  q[k]=dict(exceedances=sum(h),hosts_with_any_exceedance=sum(x>0 for x in h),max_exceedances_single_host=max(h),source_exceedance_histogram=dict(sorted(collections.Counter(h).items())),block_exceedances=block)
 q['paired_draw_outcomes']=dict(both);out[gid]=q
# Reuse ONLY already-authorized development identity closure, no protected comparison.
src=R/'positive-control-public-frame/prospective/freeze.py';b=src.read_bytes();assert H(b)=='1c417383dc2be6a31fcce72ee38ce417ce9dd089bb00260fb0ea1950ac69e537'
old=sys.argv;sys.argv=[str(src),str(R)];env={'__file__':str(src)};exec(compile(b.decode().split('# Reuse original full PUBLIC metadata loader only')[0],str(src),'exec'),env);sys.argv=old
excluded=env['exclude'];assert len(excluded)==12897
# Only aggregate overlaps with development; do not inspect identities individually or access protected data.
dev={'holdout18_overlap_development':len(hold&excluded),'surrogate36_overlap_development':len(set(by)&excluded),'external_holdout18':len(hold),'external_development36':len(by)}
strata=list(csv.DictReader(read('period_strata.csv').decode().splitlines()));assert len(strata)==3
for a,b0 in zip(strata,j['results']['stratified_results']):assert a['period_bin']==b0['period_bin'] and all(int(v)==b0[k]for k,v in a.items()if k!='period_bin')
assert sum(int(x['direct'])for x in strata)==4 and sum(int(x['correct_and_evidence'])for x in strata)==2
print(json.dumps(dict(scope='PUBLIC_EXTERNAL_GUERRA_SURROGATE_CLUSTER_AUDIT_NOT_HUNTER_FAP',pins=pins,source_hosts=36,surrogate_rows=432,each_host_draws=12,missing_event_removal_ratio_zeroed_by_original_method=sum(not r['same_period_event_removal_power_ratio']for r in rr),thresholds_exact=scores,formula_max_abs_error=err,results=out,nominal_identity_overlap_with_prior_development=dev,external_holdout_aggregate={'hosts':18,'blind_correct_period':4,'raw_correct_accepted':0,'multievent_correct_accepted':2,'raw_wrong_accepted':2,'evidence_wrong_accepted':0},sqlite_parity=True,protected_access=False,photometry_access=False,independent_nulls_certified=0,FAP=None,FPP=None,NFPP=None),sort_keys=True,indent=2))
