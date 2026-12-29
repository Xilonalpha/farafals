"""Rebind independently verified prior fixed-A continuous B fits to the exact app.
One public developmental host only. No new fits, no calibration or promotion."""
from pathlib import Path
import json,hashlib,math,struct,sys,collections
P=Path(__file__).resolve().parent
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'ACTUAL_B_BINDING_PLAN.json').read_bytes()
p=json.loads(raw)
for n,h in p['pins'].items():assert H((P/n).read_bytes())==h,n
read=lambda n:json.loads((P/n).read_bytes())
rplan=read('../fixed-b-rank-lanes/B_RANK_PLAN.json');drplan=read('../fixed-b-direct-lanes/DIRECT_PLAN.json')
rr=read('../fixed-b-rank-lanes/FIXED_B_RANK_RESULT.json');dr=read('../fixed-b-direct-lanes/DIRECT_RESULT.json')
assert {k:v['sha256'] for k,v in p['source_sha256_and_blobs'].items()}==rplan['source_sha256']
assert rplan['phase_order']==drplan['model_specification']['phases']==[0,.125,.25,.5,.75] and rplan['models']==drplan['model_specification']['models']
assert drplan['previous_rank_plan_sha256']==rr['plan_sha256']==p['pins']['../fixed-b-rank-lanes/B_RANK_PLAN.json']
assert dr['plan_sha256']==p['pins']['../fixed-b-direct-lanes/DIRECT_PLAN.json']
old=P.parent.parent/'public-terminal-audit/actual-52339825259/terminal-output/custody'
root=P/'actual-52481904684/terminal-output/custody'
a,b=[json.loads((x/'terminal-receipt.json').read_bytes())for x in (old,root)]
assert H((root/'terminal-receipt.json').read_bytes())==p['actualReceiptSha256'] and b['receiptWriterBuild']['source_exact_git_commit']==p['actualAppHead']
assert b['tic']==a['tic']==15363900
target=next(x for x in rplan['targets'] if x['tic']==15363900)
assert H((old/'terminal-receipt.json').read_bytes())==target['receipt_sha256']
assert target['native_cadence_eligible'] and target['B_rows']==11700
for lane,k in [('FITS_A','A_fits_sha256'),('FITS_B','B_fits_sha256')]:
 x=next(x for x in b['verifiedProducts'] if x['lane']==lane)
 assert x['sha256']==target[k] and x['rawCadences']==x['retainedCadences'] and x['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS'
 assert H((root/'fits'/(x['sha256']+'.fits')).read_bytes())==x['sha256']
def key(x):return (x.get('reviewLane','STANDARD_TERMINAL'),x.get('diagnostic',{}).get('minimumDays'),x.get('diagnostic',{}).get('maximumDays'),x.get('diagnostic',{}).get('spectrumIdentitySha256'))
def reviews(base):
 out={}
 for f in base.glob('reviews/*/*.json'):
  raw=f.read_bytes();x=json.loads(raw);k=key(x);assert k not in out and H(raw)==f.stem;out[k]=(f.stem,x)
 return out
A,B=reviews(old),reviews(root);assert set(A)==set(B) and len(A)==7
mapping={A[k][0]:B[k][0]for k in A};assert len(mapping)==len(set(mapping.values()))==7
def replace(x):
 if isinstance(x,str) and x in mapping:return mapping[x]
 if isinstance(x,list):return [replace(v) for v in x]
 if isinstance(x,dict):return {k:replace(v) for k,v in x.items()}
 return x
for k in A:
 x,y=dict(A[k][1]),dict(B[k][1]);assert x.pop('receiptWriterBuild')==a['receiptWriterBuild'];assert y.pop('receiptWriterBuild')==b['receiptWriterBuild'];assert replace(x)==y
mainsha,main=next((h,x['diagnostic'])for h,x in B.values() if 'alternateRankOutcomes' in x['diagnostic'])
assert len(main['alternateRankOutcomes'])==24 and len(main['astropyBls']['trialOutcomes'])==12
rankplan={(x['lane'],x['pass'],x['rank']):x for x in target['ranks']}
rankout={(x['lane'],x['pass'],x['rank']):x for x in rr['rows'] if x['tic']==15363900}
assert len(rankplan)==len(rankout)==36 and set(rankplan)==set(rankout)
rows=[]
def clock(x):return (x.get('periodDays',x.get('trialPeriodDays')),x['epochBtjd'],x['durationHours'])
def bits(x):return tuple(struct.pack('>d',v).hex() for v in x)
def validate_models(models):
 assert len(models)==3 and [x['model'] for x in models]==[0,1,2]
 for m in models:
  assert len(m['z_by_phase'])==5 and len(m['primary_minus_control_z'])==4 and all(math.isfinite(x) for x in m['z_by_phase']+m['primary_minus_control_z'])
  if 'status'in m:assert m['status']=='CONDITIONAL_JOINT_FIT_RETURNED'
 return models
for lane,R in [('KOTLIN_ALTERNATE',main['alternateRankOutcomes']),('NATIVE',main['astropyBls']['trialOutcomes'])]:
 for x in R:
  k=(lane,1,x['rank']);q=rankplan[k];o=rankout[k];s=json.loads(x['aSealPayload'])
  assert H(x['aSealPayload'].encode())==x['aSealSha256']==q['seal_sha256']==o['seal_sha256']
  assert s['row']==x['discoveryScore'] and s['row']['usesHoldoutFlux'] is False and s['stage']=='A' and s['identity']==q['rank_roster']
  g=clock(s['row']['geometry']);assert bits(g)==bits(clock(q))==bits(clock(x['box']))
  assert mapping[q['review_sha256']]==mainsha
  rows.append({'lane':lane,'rank':x['rank'],'pass':1,'a_seal_sha256':x['aSealSha256'],'actual_review_sha256':mainsha,'clock_binary64':bits(g),'clock':g,'model_scores':validate_models(o['models']),'score_scope':'PRIOR_EXACT_SOURCE_RESEARCH_B_FITS_REBOUND_NOT_EXECUTED_IN_APP','A_raw_score':x['discoveryScore']['rawScore'],'A_score_lane':x['discoveryScore']['lane']})
groups={g['band']:g for g in b['completedGrids']}
Pdirect={x['lane']:x for x in drplan['rows'] if x['tic']==15363900}
Odirect={x['lane']:x for x in dr['rows'] if x['tic']==15363900}
assert len(Pdirect)==len(Odirect)==5 and set(Pdirect)==set(Odirect)
def gridclock(g):return tuple(g[k] for k in ('winnerPeriodDays','winnerEpochBtjd','winnerDurationHours'))
for lane,q in Pdirect.items():
 o=Odirect[lane]
 if lane=='STANDARD_DIRECT':
  g=groups['STANDARD'];actualclock=gridclock(g);assert clock(main['dominantTrial'])==actualclock;h=mainsha
  assert q['geometry_provenance_sha256']==g['orderedScoreReadback']['rawArchive']['identitySha256']
 elif lane in ('SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY'):
  g=groups[lane];actualclock=gridclock(g)
  h,z=next((h,x['diagnostic'])for h,x in B.values() if x.get('reviewLane')=='SHORT_PERIOD' and x['diagnostic']['spectrumIdentitySha256']==g['spectrumIdentitySha256'])
  assert clock(z['dominantTrial'])==actualclock and not z['maskedHoldoutEvidence']['applied']
  assert q['geometry_provenance_sha256']==g['orderedScoreReadback']['rawArchive']['identitySha256']
 else:
  core=lane.removesuffix('_DIRECT')
  ah,z=next((h,x['diagnostic'])for h,x in B.values() if x.get('reviewLane')==core+'_A_ONLY_NOMINATION')
  h,hold=next((h,x['diagnostic'])for h,x in B.values() if x.get('reviewLane')==core+'_FIXED_B_REVIEW')
  assert hold['nominationSha256']==ah and z['nominationUsesHoldoutFlux'] is False
  actualclock=clock(z);assert mapping[q['geometry_provenance_sha256']]==ah
  if core=='DENSE_PHASE':assert actualclock==gridclock(groups['DENSE_PHASE_REVIEW_ONLY'])
  else:
   m=json.loads((root/'manifest.json').read_bytes());c=next(c for c in m['coherentOriginalGridRosters']if c['reviewReceiptSha256']==ah)
   assert H((root/c['path']).read_bytes())==c['sha256']==q['raw_grid_or_coherent_identity_sha256']
 assert mapping[q['review_sha256']]==h and bits(actualclock)==bits(clock(q)) and q['B_input_sha256']==target['B_fits_sha256'] and not q['prior_exact_rank_aliases']
 rows.append({'lane':lane,'rank':None,'pass':1,'actual_review_sha256':h,'clock_binary64':bits(actualclock),'clock':actualclock,'model_scores':validate_models(o['models']),'score_scope':'PRIOR_EXACT_SOURCE_RESEARCH_B_FITS_REBOUND_NOT_EXECUTED_IN_APP'})
assert len(rows)==41
adjudication=(P/'ACTUAL_B_BINDING_DUPLICATE_ADJUDICATION.json').read_bytes()
groups=collections.defaultdict(list)
for x in rows:groups[x['clock_binary64']].append(x)
assert len(groups)==40
duplicates=[]
for k,v in groups.items():
 if len(v)>1:
  assert all(x['model_scores']==v[0]['model_scores'] for x in v)
  duplicates.append({'route_instances':[(x['lane'],x['rank']) for x in v],'clock_binary64':k,'all_model_summaries_identical':True})
assert len(duplicates)==1
# Exact all previously native source clocks (two already-authorized public cases).
prior_groups=collections.defaultdict(list)
for t in rplan['targets']:
 if not t['native_cadence_eligible']:continue
 for x in t['ranks']:
  prior_groups[(t['tic'],t['B_fits_sha256'],bits(clock(x)))].append((x['lane'],x['pass'],x['rank']))
for x in drplan['rows']:
 prior_groups[(x['tic'],x['B_input_sha256'],bits(clock(x)))].append((x['lane'],x['pass'],None))
assert sum(map(len,prior_groups.values()))==111 and len(prior_groups)==110
assert sorted(len(v) for v in prior_groups.values())==[1]*109+[2]
unique=[v[0] for v in groups.values()] # fixed route order, only exact identical B output aliases
rows.sort(key=lambda x:(x['lane'],x['rank'] or 0))
summary=[]
for i,model in enumerate(rplan['models']):
 ms=[x['model_scores'][i] for x in unique]
 primary=[m['z_by_phase'][0] for m in ms];worst=[min(m['primary_minus_control_z']) for m in ms]
 summary.append({'model_index':i,'reference_model_amplitude_relative_flux_and_correlation_days':model,'n_geometries':len(ms),'primary_conditional_z_range':[min(primary),max(primary)],'minimum_of_four_control_contrasts_range':[min(worst),max(worst)],'max_over_geometries_of_minimum_of_four_control_contrasts':max(worst),'all_four_contrasts_positive_count':sum(x>0 for x in worst)})
cust=read('ACTUAL_APP_CUSTODY_RESULT.json')
out={'scope':p['scope'],'plan_sha256':H(raw),'actualAppHead':p['actualAppHead'],'actualReceiptSha256':p['actualReceiptSha256'],'source_binding':p['source_sha256_and_blobs'],'no_protected_access':True,'new_photometry':False,'new_fits_executed':0,'A_raw_grid_maxima_separate_units':cust['grids'],'A_native_roster_counts':cust['native'],'A_coherent_separate_units':cust['coherent'],'B_route_instances':len(rows),'B_exact_unique_geometries':len(unique),'B_duplicate_aliases':duplicates,'B_conditional_models_per_geometry':3,'B_phase_scores_evaluated_route_instances':len(rows)*3*5,'B_joint_contrasts_evaluated_route_instances':len(rows)*3*4,'B_exact_unique_model_specs':len(unique)*3,'B_exact_unique_phase_score_specs':len(unique)*3*5,'B_exact_unique_contrast_specs':len(unique)*3*4,'prior_native_cases_route_instances':sum(map(len,prior_groups.values())),'prior_native_cases_exact_unique_geometry_specs':len(prior_groups),'prior_native_cases_model_fit_instances':sum(map(len,prior_groups.values()))*3,'prior_native_cases_exact_unique_model_specs':len(prior_groups)*3,'adjudication_sha256':H(adjudication),'phase_order':rplan['phase_order'],'model_summary':summary,'rows':rows,'worker_scientific_decision':b['workerScientificDecision'],'worker_operational_binary':b['operationalBinaryEndpoint']['binaryDecision'],'scientific_unresolved_reasons':b['terminalFamilyEndpoint']['reasons'],'actual_full_family_statistic':None,'actual_FAP':None,'calibration_eligible':False}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
