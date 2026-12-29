"""Bind all archived visited B clocks to exact actual worker A receipts and fixed-reference vectors.
No cross-lane score mapping, calibration, source exclusion or probability."""
from pathlib import Path
import hashlib,json,zipfile,gzip,struct,collections,sys,math
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
def load(n,sha):raw=(p/n).read_bytes();assert H(raw)==sha;return json.loads(raw)
def gz(n,zsha,rawsha):b=(p/n).read_bytes();assert H(b)==zsha;raw=gzip.decompress(b);assert H(raw)==rawsha;return json.loads(raw)
rankraw=gz('native-prior-b/SINTESYS-original-Kotlin-B-303-conditional-fits.json.gz','e922265dbe2be61835550584248073e4811e89910bbbbe8241cf8924e61aad2a','eaf425ef5f82c837bc63e6d5bc78c35b6032c39646458cec98d5a73d5a8968fe');directraw=gz('native-prior-b/SINTESYS-original-Kotlin-B-30-direct-conditional-fits.json.gz','176da26064acb039357543a8e3725721b5fc61dd8437069412c4c7dab09acc9b','396a476fc866085cede793a27183d75a5b5298ba78a27f56cee1d39e32c5d61e');bound=gz('ACTUAL_B_BOUND_VECTOR.json.gz','d6f324343122a712d660f114baeba66bd117a6abfafc780bbf29024211cc5bd0','d5e78cc31c49adfae1807727d4ff92002532c219226b20bd06d77c17b7eb6d12');group=load('GROUPED_B_RESULT.json','57c8d0c2c00c3dee5ed0ad0d3a91443b05215b09303cc34ed7d1782e292b1642');gdirect=load('GROUPED_DIRECT_RESULT.json','5164a1e64ac550c94ee5fee62ffa8a22d60ba26d2c9aff4b91cee96f91d16a85');rebindings=load('RESULT.json','892670467eb9e816e880cd720d808be76123b480dda6382c451c279eea235f98');
firstcust=load('ACTUAL_APP_CUSTODY_RESULT.json','3d59b7cba6f998e533346a58a8625a5fae17e1211a073a1505d94763e4605a6d');firstsum=load('ACTUAL_B_BOUND_SUMMARY.json','9b38dde46215641e12d24db0c3c4a5bfbb2d96f6e824a4cf099e77432d9bbf53');rankagg=load('FIXED_B_RANK_AGGREGATE.json','e74addb0f151edeffdfcfe35603a3bd22743bb7462d2241f82c581d54eea1211');directagg=load('DIRECT_RESULT.json','b40c7ddc07e10fcd06b6d4fef22df7f433e89677257e10e13b052780138d73f8');
rankidx={(r['tic'],r['pass'],r['lane'],r['rank']):r for r in rankraw['rows']};diridx={(r['tic'],r['lane']):r for r in directraw['rows']};assert len(rankidx)==101 and len(diridx)==10
bidx={(r['pass'],r['lane'],r['rank']):r for r in bound['rows']};assert len(bidx)==41
gidx={(r['pass'],r['lane'],r['rank']):r for r in group['rows']};gdidx={r['pass']:r for r in gdirect['rows']};assert len(gidx)==27 and len(gdidx)==2

def compact_native(x):
 out=[]
 for m in x['models']:
  assert m['status']=='CONDITIONAL_JOINT_FIT_RETURNED';ph=m['fit']['phases'];assert [v['phase'] for v in ph]==[0,.125,.25,.5,.75];out.append({'model':m['model'],'status':m['status'],'signed_z':[v['signedDepth']/v['conditionalError'] for v in ph],'primary_minus_control_z':[v['primaryMinusControlDepth']/v['differenceConditionalError'] for v in ph[1:]],'template_rows':[v['templateRows'] for v in ph]})
 return out

def compact_group(x):
 out=[]
 for m in x['models']:
  if m['status']!='CONDITIONAL_JOINT_FIT_RETURNED':out.append({'model':m['model'],'status':m['status'],'signed_z':None,'primary_minus_control_z':None,'template_rows':x.get('exact_template_rows_by_phase')})
  else:out.append({'model':m['model'],'status':m['status'],'signed_z':m['signed_z'],'primary_minus_control_z':m['primary_minus_control_z'],'template_rows':[v['template_rows'] for v in m['template_coverage']]})
 return out

def bits(clock):return [struct.pack('>d',v).hex() for v in clock]
def check_first(row,clock,models,review):
 b=bidx.pop((row['pass'],row['lane'],row['rank']));assert b['clock_binary64']==bits(clock) and b['actual_review_sha256']==review
 for x,y in zip(models,b['model_scores'],strict=True):assert x['model']==y['model'] and np.allclose(x['signed_z'],y['z_by_phase'],rtol=1e-12,atol=1e-12) and np.allclose(x['primary_minus_control_z'],y['primary_minus_control_z'],rtol=1e-12,atol=1e-12)

def raw_file(z,root,m,path):
 e=next(x for x in m['files'] if x['path']==path);raw=z.read(root+path);assert len(raw)==e['bytes'] and H(raw)==e['sha256'];return raw
cases=[];led=[]
for tic,fn,sha,root in [(15363900,'actual-app-success.zip','b7f964e89a220db0db220a22074fbc90fb9bee8978fc4dbda71a700210a3b551','terminal-output/custody/'),(231717326,'exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/231717326/custody/'),(259377017,'exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/259377017/custody/')]:
 assert H((p/fn).read_bytes())==sha
 with zipfile.ZipFile(p/fn) as z:
  raw=z.read(root+'terminal-receipt.json');r=json.loads(raw);m=json.loads(z.read(root+'manifest.json'));assert H(raw)==m['terminalReceiptSha256'] and tic==r['tic'];assert r['terminalFamilyEndpoint']['completeFamilyMaximum'] is None
  rev={};grids={}
  for h in r['unpromotedEvidenceSha256']:
   n=next(n for n in z.namelist() if n.startswith(root) and n.endswith('/'+h+'.json'));body=z.read(n);assert H(body)==h;rev[h]=json.loads(body)
  for g in r['completedGrids']:
   key=g['pass'],g['band'];assert key not in grids;id=g['orderedScoreReadback']['rawArchive']['identitySha256'];buf=raw_file(z,root,m,'ordered-grid-v1/'+id[:2]+'/'+id+'.bin');a=np.frombuffer(buf,dtype='>f8',offset=108);assert len(a)==g['completedGridPoints'] and np.isfinite(a).all();assert int(a.argmax())==g['orderedScoreReadback']['firstMaximumOrdinal'];grids[key]={'pass':g['pass'],'band':g['band'],'raw_score_archive_identity':id,'raw_score_archive_sha256':H(buf),'local_raw_maximum':float(a.max()),'local_score_units':'KOTLIN_BLS_SIGNAL_RESIDUE_WEIGHTING_SPECIFIC','periods':len(a),'finite_windows':g['windowCountCheckpointEvidence']['finiteInformationWindows'],'clock':[g[k] for k in ('winnerPeriodDays','winnerEpochBtjd','winnerDurationHours')],'spectrum_identity':g['spectrumIdentitySha256']}
  coherent=[]
  for c in m['coherentOriginalGridRosters']:
   buf=raw_file(z,root,m,c['path']);magic,n,d,origin,f0,df=struct.unpack('>4siiddd',buf[:36]);assert magic==b'COH1';rec=list(struct.iter_unpack('>dqq',buf[36+8*d:]));assert len(rec)==n and sum(x[2] for x in rec)==0;coherent.append({'review_sha256':c['reviewReceiptSha256'],'archive_sha256':H(buf),'records':n,'finite_windows':sum(x[1] for x in rec),'local_raw_maximum':max(x[0] for x in rec),'score_units':'COHERENT_CONDITIONAL_WHITE_GAIN_NOT_BLS'})
  bprod=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B');B=bprod['sha256'];masktrace={q['pass']:q['detail'] for q in r['analysisLaneTrace']['lanes'] if q['lane']=='RESIDUAL_CONTINUATION' and 'mask' in q.get('detail',{})}
  for h,entry in rev.items():
   d=entry['diagnostic']
   if entry.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW':assert H(d['candidateRawJson'].encode())==d['candidateBytesSha256'];d=json.loads(d['candidateRawJson'])
   if 'astropyBls' not in d:continue
   pn=d.get('pass',d.get('searchPass'));assert type(pn)==int
   for lane,rs in [('NATIVE',d['astropyBls']['trialOutcomes']),('KOTLIN_ALTERNATE',d.get('alternateRankOutcomes',[]))]:
    for x in rs:
     seal=x['aSealPayload'];assert H(seal.encode())==x['aSealSha256'];s=json.loads(seal);assert s['row']==x['discoveryScore'] and s['stage']=='A' and s['rank']==x['rank'] and s['row']['usesHoldoutFlux'] is False;g=s['row']['geometry'];clock=[g[k] for k in ('periodDays','epochBtjd','durationHours')]
     if tic==231717326:
      q=gidx.pop((pn,lane,x['rank']));assert q['seal_sha256']==x['aSealSha256'];models=compact_group(q);scope='GROUPED_REFERENCE_EXACT_ORIGINAL_KOTLIN_PARITY'
     else:
      q=rankidx.pop((tic,pn,lane,x['rank']));assert q['seal_sha256']==x['aSealSha256'];models=compact_native(q);scope='NATIVE_PRIOR_KOTLIN_REFERENCE_REBOUND_EXACT_A_SEAL'
     if tic==15363900:check_first({'pass':pn,'lane':lane,'rank':x['rank']},clock,models,h)
     led.append({'tic':tic,'pass':pn,'lane':lane,'rank':x['rank'],'review_sha256':h,'A_seal_sha256':x['aSealSha256'],'A_score_lane':s['row']['lane'],'A_score_status':s['row']['scoreStatus'],'A_raw_score':s['row'].get('rawScore'),'A_raw_score_bits':s['row'].get('rawScoreBits'),'clock_binary64':bits(clock),'B_fits_sha256':B,'B_models':models,'B_score_scope':scope,'calibration_eligible':False})
  # Bind direct original geometry to the grid maximum or coherent A-only nomination.
  for (pn,band),g in grids.items():
   lane={'STANDARD':'STANDARD_DIRECT','SHORT_REVIEW_ONLY':'SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY':'ULTRA_REVIEW_ONLY','DENSE_PHASE_REVIEW_ONLY':'DENSE_PHASE_DIRECT'}[band];clock=g['clock'];origin=g['raw_score_archive_identity'];review=None
   if band=='STANDARD':
    review=next(h for h,entry in rev.items() if (entry.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW' and entry.get('reviewPass')==pn) or (entry.get('reviewLane') is None and entry['diagnostic'].get('pass')==pn));
    dd=rev[review]['diagnostic'];dd=json.loads(dd['candidateRawJson'])if rev[review].get('reviewLane')=='PREHISTORY_CANDIDATE_RAW' else dd;actual=[dd['period'],dd['epoch'],dd['duration']] if 'period'in dd and 'epoch'in dd else [dd['dominantTrial']['trialPeriodDays'],dd['dominantTrial']['epochBtjd'],dd['dominantTrial']['durationHours']];assert bits(actual)==bits(clock)
   elif band in ('SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY'):
    review=next(h for h,x in rev.items() if x.get('reviewLane')=='SHORT_PERIOD' and x['diagnostic']['spectrumIdentitySha256']==g['spectrum_identity']);tt=rev[review]['diagnostic']['dominantTrial'];assert bits([tt['trialPeriodDays'],tt['epochBtjd'],tt['durationHours']])==bits(clock)
   else:
    nomination=next(h for h,x in rev.items() if x.get('reviewLane')=='DENSE_PHASE_A_ONLY_NOMINATION');nd=rev[nomination]['diagnostic'];assert nd['nominationUsesHoldoutFlux'] is False and bits([nd['periodDays'],nd['epochBtjd'],nd['durationHours']])==bits(clock);review=next(h for h,x in rev.items() if x.get('reviewLane')=='DENSE_PHASE_FIXED_B_REVIEW' and x['diagnostic']['nominationSha256']==nomination);origin=nomination
   if tic==231717326:
    q=gdidx.pop(pn)
    if q['status']=='EXACT_PRIOR_A_CLOCK_AND_B_INPUT_ALIAS_NOT_REEVALUATED':
     a=q['alias'];prior=next(v for v in group['rows'] if (v['pass'],v['lane'],v['rank'])==(a['pass'],a['lane'],a['rank']));assert prior['models']==q['models'];q=dict(q,exact_template_rows_by_phase=prior['exact_template_rows_by_phase'])
    models=compact_group(q);scope='GROUPED_DIRECT_NEW_OR_EXACT_PRIOR_ALIAS'
   else:
    q=diridx.pop((tic,lane));models=compact_native(q);scope='NATIVE_PRIOR_KOTLIN_REFERENCE_REBOUND_EXACT_A_GEOMETRY';old=q['geometry_provenance_sha256'];
    if tic==259377017:assert old==origin or rebindings['cases'][str(tic)]['review_ref_rebindings'].get(old)==origin
   if tic==15363900:check_first({'pass':pn,'lane':lane,'rank':None},clock,models,review)
   led.append({'tic':tic,'pass':pn,'lane':lane,'rank':None,'review_sha256':review,'A_grid_or_nomination_identity':origin,'A_score_lane':g['local_score_units'],'A_raw_score':g['local_raw_maximum'],'clock_binary64':bits(clock),'B_fits_sha256':B,'B_models':models,'B_score_scope':scope,'calibration_eligible':False})
  for c in coherent:
   origin=c['review_sha256'];nd=rev[origin]['diagnostic'];assert nd['nominationUsesHoldoutFlux'] is False;clock=[nd['periodDays'],nd['epochBtjd'],nd['durationHours']];review=next(h for h,x in rev.items() if x.get('reviewLane')=='COHERENT_FIXED_B_REVIEW' and x['diagnostic']['nominationSha256']==origin);q=diridx.pop((tic,'COHERENT_DIRECT'));models=compact_native(q);old=q['geometry_provenance_sha256'];assert tic==15363900 or old==origin or rebindings['cases'][str(tic)]['review_ref_rebindings'].get(old)==origin
   if tic==15363900:check_first({'pass':1,'lane':'COHERENT_DIRECT','rank':None},clock,models,review)
   led.append({'tic':tic,'pass':1,'lane':'COHERENT_DIRECT','rank':None,'review_sha256':review,'A_grid_or_nomination_identity':origin,'A_score_lane':c['score_units'],'A_raw_score':c['local_raw_maximum'],'clock_binary64':bits(clock),'B_fits_sha256':B,'B_models':models,'B_score_scope':'NATIVE_PRIOR_KOTLIN_REFERENCE_REBOUND_EXACT_A_GEOMETRY','calibration_eligible':False})
  cases.append({'tic':tic,'receipt_sha256':H(raw),'operational_status':r['operationalBinaryEndpoint']['status'],'operational_binary':r['operationalBinaryEndpoint']['binaryDecision'],'worker_decision':r['workerScientificDecision'],'scientific_status':r['terminalFamilyEndpoint']['status'],'scientific_reasons':r['terminalFamilyEndpoint']['reasons'],'conditional_route_reasons':r['conditionalTerminalOpportunity']['routeReasons'],'A_grid_evidence':list(grids.values()),'A_coherent_evidence':coherent,'B_fits_sha256':B,'residual_masks':masktrace})
assert not rankidx and not diridx and not bidx and not gidx and not gdidx and len(led)==140
by=collections.defaultdict(list)
for i,r in enumerate(led):by[(r['tic'],r['pass'],r['B_fits_sha256'],*r['clock_binary64'])].append(i)
assert len(by)==138;dups=[]
for k,v in by.items():
 if len(v)>1:
  a,b=(led[i] for i in v);assert len(v)==2
  for x,y in zip(a['B_models'],b['B_models'],strict=True):
   assert x['status']==y['status'] and x['template_rows']==y['template_rows']
   for field in ('signed_z','primary_minus_control_z'):
    assert (x[field] is None and y[field] is None) or (x[field] is not None and y[field] is not None and np.allclose(x[field],y[field],rtol=1e-10,atol=1e-10))
  dups.append([{'tic':led[i]['tic'],'pass':led[i]['pass'],'lane':led[i]['lane'],'rank':led[i]['rank']} for i in v])
for c in cases:
 sub=[r for r in led if r['tic']==c['tic']];c['B_route_instances']=len(sub);c['B_unique_fixed_geometries']=len({k for k in by if k[0]==c['tic']});c['B_status_counts']=dict(collections.Counter(m['status'] for r in sub for m in r['B_models']))
counts=collections.Counter(m['status'] for r in led for m in r['B_models']);unique_counts=collections.Counter(m['status'] for v in by.values()for m in led[v[0]]['B_models']);assert counts=={'CONDITIONAL_JOINT_FIT_RETURNED':405,'NO_ESTIMABLE_JOINT_FIT':15} and unique_counts=={'CONDITIONAL_JOINT_FIT_RETURNED':402,'NO_ESTIMABLE_JOINT_FIT':12};out={'scope':'ACTUAL_VISITED_PUBLIC_WORKER_A_B_EVIDENCE_LEDGER_NOT_CALIBRATED_WHOLE_FAMILY','cases':cases,'raw_B_route_instances':len(led),'unique_exact_B_geometry_specs':len(by),'exact_B_geometry_aliases':dups,'B_model_status_counts_route_instances':dict(counts),'B_model_status_counts_exact_unique':dict(unique_counts),'B_finite_signed_phase_scores_route_instances':405*5,'B_finite_contrasts_route_instances':405*4,'A_grid_records':sum(len(c['A_grid_evidence']) for c in cases),'A_grid_periods':sum(g['periods'] for c in cases for g in c['A_grid_evidence']),'A_finite_grid_windows':sum(g['finite_windows'] for c in cases for g in c['A_grid_evidence']),'A_coherent_frequencies':sum(g['records'] for c in cases for g in c['A_coherent_evidence']),'A_coherent_finite_templates':sum(g['finite_windows'] for c in cases for g in c['A_coherent_evidence']),'A_archived_refit_ranks':sum(r['rank'] is not None for r in led),'rows':led,'rankable_complete_family_maximum':None,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry_downloads':0,'scope_warning':'These are route instances and conditional reference-model values, not independent trials or a complete universal adaptive family. No cross-lane tail map or validated null law.'};print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
