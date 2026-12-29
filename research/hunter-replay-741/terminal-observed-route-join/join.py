"""Join existing actual A seals, B gate and morphology receipts without cross-clock substitution."""
from pathlib import Path
import collections as C,hashlib,json,math,struct,sys,zipfile
H=lambda b:hashlib.sha256(b).hexdigest()
base=Path(sys.argv[1])
def pinned(p,sha):
 b=p.read_bytes();assert H(b)==sha,p;return b
prior=json.loads(pinned(base/'OBSERVED_TERMINAL_VECTOR.json','1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'))
artifact=base/'exact-app-cumulative-replay/new.zip'
pinned(artifact,'723c99ba0769ed1339a648472335999b550783b6f26a593fff28cb3c057d0d18')
pinned(base/'exact-app-cumulative-replay/gate-rebuild.json','38a32af00a8498e14552c3eef08b6ca2adef63a4668e466e42429a9d41d487ed')
pinned(base/'terminal-split-alias-capture/PlanetHunterPolicy.kt','b19ec47893541522ac2d6e658648d559d7723b7f4a30e2311f04bb9f8c67bb80')
z=zipfile.ZipFile(artifact);assert z.testzip() is None
def bits(x):return struct.pack('>d',x).hex()
def signedbits(s):return struct.pack('>q',int(s)).hex()
def double(s):return None if s is None else struct.unpack('>d',struct.pack('>q',int(s)))[0]
def clock(q):return [signedbits(q[k+'Bits']) for k in ('period','epoch','durationHours')]
def exactclock(box):return [bits(box.get('periodDays',box.get('trialPeriodDays'))),bits(box['epochBtjd']),bits(box['durationHours'])]
def digest(obj):return H(json.dumps(obj,sort_keys=True,separators=(',',':'),allow_nan=False).encode())
def morphology(q):
 o=double(q['oddEvenSigmaDiffBits']);s=double(q['secondarySnrBits'])
 valid=o is not None and math.isfinite(o) and s is not None and math.isfinite(s)
 passed=valid and 0<=o<=3 and s<3
 assert passed==q['vetoPass']
 return 'MEASURED_PASS' if passed else 'MEASURED_VETO' if (o is not None and math.isfinite(o) and o>3) or (s is not None and math.isfinite(s) and s>=3) else 'UNAVAILABLE_OR_INVALID'
lookup={(x['tic'],x['pass'],x['lane'],x['rank']):(i,x) for i,x in enumerate(prior['rows']) if x['tic'] in (231717326,259377017)}
assert len(lookup)==99
out=[]
def register(tic,pn,lane,rank,box,ga,gb,gate,gate_status,raw_review,seal=None):
 i,old=lookup.pop((tic,pn,lane,rank));assert old['clock_binary64']==exactclock(box)
 assert all(clock(q)==old['clock_binary64'] for q in (ga,gb))
 assert all(q['scope']=='ACTUAL_MORPHOLOGY_OPERANDS_NOT_FAP' and q['calibrationEligible'] is False for q in (ga,gb))
 assert gate['scope']=='ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP' and gate['calibrationEligible'] is False
 if 'periodBits' in gate:assert clock(gate)==old['clock_binary64']
 phases=gate['phases'];assert [v['percent'] for v in phases]==[0,25,50,75]
 covered,supported=phases[0]['gateCovered'],phases[0]['gateSupported'];control=max((a['gateSupported'] or 0) for a in phases[1:]);allcov=all((v['gateCovered'] or 0)>0 for v in phases[1:])
 repeat=gate_status=='REPEATED' and covered>=(3 if pn==1 else 4) and supported==covered and allcov and control==0
 ma,mb=morphology(ga),morphology(gb)
 if seal is not None:assert seal==old['A_seal_sha256']
 out.append({'ordinal':i,'tic':tic,'pass':pn,'lane':lane,'rank':rank,'clock':old['clock_binary64'],'A_seal':seal,'actual_review_sha256':raw_review,'A_morphology_digest':digest(ga),'B_morphology_digest':digest(gb),'B_gate_digest':digest(gate),'B_status':gate_status,'B_covered':covered,'B_supported':supported,'B_control_hits':control,'B_controls_covered':allcov,'B_repeat':repeat,'A_morphology':ma,'B_morphology':mb,'both_morphology_pass':ma==mb=='MEASURED_PASS','repeat_and_morphology_pass':repeat and ma==mb=='MEASURED_PASS'})
def basegate(d):return next(q for q in d['researchGateWindowEvidence']['routes'] if q['route']=='BASELINE')
for tic in (231717326,259377017):
 pref=f'terminal-output/{tic}/custody/';r=json.loads(z.read(pref+'terminal-receipt.json'));rv={}
 for h in r['unpromotedEvidenceSha256']:
  n=next(n for n in z.namelist() if n.startswith(pref+'reviews/') and n.endswith('/'+h+'.json'));body=z.read(n);assert H(body)==h;rv[h]=json.loads(body)
 for review,entry in rv.items():
  d=entry['diagnostic']
  if entry.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW':
   assert H(d['candidateRawJson'].encode())==d['candidateBytesSha256'];d=json.loads(d['candidateRawJson'])
  if 'astropyBls' not in d:continue
  pn=d.get('pass',d.get('searchPass'))
  for lane,seq in [('NATIVE',d['astropyBls']['trialOutcomes']),('KOTLIN_ALTERNATE',d.get('alternateRankOutcomes',[]))]:
   for a in seq:
    assert H(a['aSealPayload'].encode())==a['aSealSha256'];seal=json.loads(a['aSealPayload']);assert seal['row']==a['discoveryScore'] and seal['rank']==a['rank'] and seal['row']['usesHoldoutFlux'] is False
    old=lookup[(tic,pn,lane,a['rank'])][1];sr=seal['row'];assert sr['lane']==old['A_score_lane'] and sr['rawScoreBits']==old['A_raw_score_bits'] and bits(sr['rawScore'])==bits(old['A_raw_score'])
    b=a['box'];assert b is not None and exactclock(b)==exactclock(seal['row']['geometry']);ga,gb=b['morphologyResearchEvidence'];assert (ga['route'],gb['route'])==('RANK_A','RANK_B')
    assert ga['vetoPass']==b['A_morphologyPass'] and gb['vetoPass']==b['B_morphologyPass']
    g=b['B_gateWindowEvidence'];status=b['fixedBStatus'] if lane=='NATIVE' else b['holdoutStatus']
    pp=g['phases'];assert (pp[0]['gateCovered'],pp[0]['gateSupported'])==(b['coveredB'],b['supportedB']) if lane=='NATIVE' else (pp[0]['gateCovered'],pp[0]['gateSupported'])==(b['holdoutCovered'],b['holdoutSupported'])
    register(tic,pn,lane,a['rank'],b,ga,gb,g,status,review,a['aSealSha256'])
 # direct: use exact executed grid geometry and its same-pass worker path only
 for g in r['completedGrids']:
  pn=g['pass'];lane=g['band'];box={'periodDays':g['winnerPeriodDays'],'epochBtjd':g['winnerEpochBtjd'],'durationHours':g['winnerDurationHours']}
  if lane=='STANDARD':
   review,entry=next((h,e) for h,e in rv.items() if (e.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW' and e.get('reviewPass')==pn) or (e.get('reviewLane') is None and e['diagnostic'].get('pass')==pn))
   tr=next((v['detail'] for v in r['analysisLaneTrace']['lanes'] if v['pass']==pn and v['lane']=='STANDARD_FIXED_B_AND_MORPHOLOGY' and v['status']=='NUMERICAL_GATE_RETURNED'),None)
   if tr is not None:ga,gb=tr['morphologyResearchEvidence'];gate=next(q for q in tr['B_researchGateWindowEvidence']['routes'] if q['route']=='BASELINE');status=gate['gateStatus']
   else:
    q=entry['diagnostic']['dominantFixedBReview'];ga,gb=q['morphologyResearchEvidence'];gate=q['B_gateWindowEvidence'];status=q['status']
   name='STANDARD_DIRECT'
  elif lane in ('SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY'):
   review,entry=next((h,e) for h,e in rv.items() if e.get('reviewLane')=='SHORT_PERIOD' and e['diagnostic']['spectrumIdentitySha256']==g['spectrumIdentitySha256'])
   d=entry['diagnostic'];ga,gb=d['morphologyResearchEvidence'];gate=basegate(d['maskedHoldoutEvidence']);status=gate['gateStatus'];name=lane
  else:
   nomination,e=next((h,e) for h,e in rv.items() if e.get('reviewLane')=='DENSE_PHASE_A_ONLY_NOMINATION')
   assert exactclock(e['diagnostic'])==exactclock(box) and e['diagnostic']['nominationUsesHoldoutFlux'] is False
   review,entry=next((h,e) for h,e in rv.items() if e.get('reviewLane')=='DENSE_PHASE_FIXED_B_REVIEW' and e['diagnostic']['nominationSha256']==nomination)
   d=entry['diagnostic'];ga,gb=d['morphologyResearchEvidence'];gate=d['B_gateWindowEvidence'];status=d['B_status'];name='DENSE_PHASE_DIRECT'
  old=lookup[(tic,pn,name,None)][1];assert bits(old['A_raw_score'])==bits(g['maximumBlsSignalResidue'])
  register(tic,pn,name,None,box,ga,gb,gate,status,review)
 for n,e in rv.items():
  if e.get('reviewLane')!='COHERENT_A_ONLY_NOMINATION':continue
  a=e['diagnostic'];assert a['nominationUsesHoldoutFlux'] is False
  review,v=next((h,v) for h,v in rv.items() if v.get('reviewLane')=='COHERENT_FIXED_B_REVIEW' and v['diagnostic']['nominationSha256']==n)
  d=v['diagnostic'];gate=basegate(d['heldout'])
  old=lookup[(tic,1,'COHERENT_DIRECT',None)][1];assert bits(old['A_raw_score'])==bits(a['rawMaximumConditionalWhiteGain'])
  register(tic,1,'COHERENT_DIRECT',None,a,a['morphologyResearchEvidence'],d['morphologyResearchEvidence'],gate,gate['gateStatus'],review)
assert not lookup and len(out)==99
out.sort(key=lambda r:r['ordinal'])
groups=C.defaultdict(list);unknown=0
for r in out:
 old=prior['rows'][r['ordinal']]
 for m in old['B_models']:
  if m['status']!='CONDITIONAL_JOINT_FIT_RETURNED':unknown+=1;continue
  group=(r['tic'],r['pass'],r['lane'],old['A_score_lane'],old['B_score_scope'],old['B_fits_sha256'],m['model'])
  vec=(old['A_raw_score'],m['signed_z'][0],*m['primary_minus_control_z'])
  assert all(math.isfinite(x) for x in vec)
  groups[group].append((r,vec))
def dom(a,b):return all(x>=y for x,y in zip(a,b)) and any(x>y for x,y in zip(a,b))
def frontier(v):return [a for a in v if not any(dom(b[1],a[1]) for b in v)]
stats={}
for flag in ('both_morphology_pass','repeat_and_morphology_pass'):
 counts=C.Counter();witness=[]
 for key,v in groups.items():
  oldfront=frontier(v);eligible=[x for x in v if x[0][flag]];filtered=[x for x in oldfront if x[0][flag]];newfront=frontier(eligible)
  counts['eligible_model_instances']+=len(eligible);counts['filtered_frontier_instances']+=len(filtered);counts['gate_first_frontier_instances']+=len(newfront)
  counts['families_eligible']+=bool(eligible)
  if eligible and not filtered:counts['families_wrongly_emptied']+=1
  for a in newfront:
   if a not in filtered:
    counts['newly_retained_frontier_instances']+=1
    w=[b[0]['ordinal'] for b in oldfront if dom(b[1],a[1])]
    assert w and all(not prior_r[0][flag] for prior_r in oldfront if dom(prior_r[1],a[1]))
    witness.append({'family':key,'route':a[0]['ordinal'],'dominated_by_ineligible_original_frontier':w})
 stats[flag]={'counts':dict(counts),'witnesses':witness}
per={}
for tic in (231717326,259377017):
 rows=[x for x in out if x['tic']==tic]
 per[str(tic)]={'routes':len(rows),'B_repeat':sum(x['B_repeat'] for x in rows),'both_morphology_pass':sum(x['both_morphology_pass'] for x in rows),'both':sum(x['repeat_and_morphology_pass'] for x in rows),'lanes':{l:dict(C.Counter((('repeat_and_morphology_pass' if x['repeat_and_morphology_pass'] else 'not_both') for x in rows if x['lane']==l))) for l in sorted({x['lane'] for x in rows})}}
print(json.dumps({'scope':'ACTUAL_SAME_ROUTE_GATE_AWARE_FRONTIER_NOT_A_CALIBRATION_STATISTIC','route_count':len(out),'finite_model_instances':sum(map(len,groups.values())),'unestimable_model_instances':unknown,'per_target':per,'frontier_order':stats,'rows':out,'FAP':None,'FPP':None,'NFPP':None,'protectedAccess':False},indent=2,sort_keys=True,allow_nan=False))
