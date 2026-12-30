"""Reconcile all executed A rank operands against real selected-roster digests."""
import collections,hashlib,json,math,pathlib,struct,zipfile
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'RANK_PLAN.json').read_bytes());p=P/'public-terminal-worker-52842120499.zip';assert H(p.read_bytes())==plan['artifact_sha256']
def bits(x):return str(struct.unpack('>q',struct.pack('>d',x))[0])
def period_hash(rows):return H('\n'.join(r[0] for r in rows).encode())
out=[];total_native=total_alt=skipped=0
with zipfile.ZipFile(p)as z:
 for name in [x for x in z.namelist()if x.endswith('terminal-receipt.json')]:
  pre=name.removesuffix('terminal-receipt.json');tr=json.loads(z.read(name));mf=json.loads(z.read(pre+'manifest.json'));assert H(z.read(name))==mf['terminalReceiptSha256'];scope=tr['campaign'];lanes={(v['pass'],v['lane']):v for v in tr['analysisLaneTrace']['lanes']};rvs=[]
  for n in z.namelist():
   if n.startswith(pre+'reviews/') and n.endswith('.json'):
    b=z.read(n);assert H(b)==pathlib.Path(n).stem;rvs.append(json.loads(b))
  coherent=[]
  for rv in rvs:
   if rv.get('reviewLane')=='COHERENT_A_ONLY_NOMINATION':
    v=rv['diagnostic']; assert v['nominationUsesHoldoutFlux'] is False
    coherent.append({'model':'TWO_A_SEGMENT_FREE_INTERCEPTS','local_observed_maximum_Q':v['rawMaximumConditionalWhiteGain'],'finite_templates':v['evaluatedFiniteInformationTemplates'],'same_nuisance_model_as_standard':False,'receipt_comparable_flag':v['rawScoreIsComparableToBlsOrNativeLikelihood']})
  for g in tr['completedGrids']:
   if g['band']!='STANDARD':continue
   passn=g['pass'];rs=g['selectedRankRoster']; W=g['researchDiagonalWeightContrast']['totalWeight']; nativelane=lanes[passn,'ASTROPY_REFIT'];altlane=lanes[passn,'ALTERNATE_REFIT'];assert nativelane['status']=='RANKS_RETURNED'
   matches=[r for r in mf['nativeStatusRosters']if r['orderedRequestedPeriodBitsSha256']==rs['nativeOrderedPeriodBitsSha256'] and r['validationSeriesIdentitySha256']==g['gridExecutionScope']['validationSeriesIdentitySha256']]
   assert len(matches)==1;m=matches[0];assert m['measuredRanks']==m['requestedRanks']==rs['nativeRequestedRanks']==len(m['sidecars'])
   native=[]
   for k,x in enumerate(m['sidecars'],1):
    b=z.read(pre+x['path']); assert H(b)==x['sha256'];d=json.loads(b);s=d['aSealPayload'];assert H(s.encode())==d['aSealSha256']==x['aSealSha256'];s=json.loads(s);r=s['row'];assert s['rank']==k==d['rank'] and s['periodBits']==d['trialPeriodBits'] and r['usesHoldoutFlux'] is False
    v=r['geometry'];assert r['scoreStatus']=='FINITE_UNCENSORED_SCORE' and bits(v['logLikelihood'])==r['rawScoreBits'] and v['conditionalSnr']==v['relativeDepth']/v['conditionalDepthError']
    native.append((d['trialPeriodBits'],v['conditionalSnr']**2))
   assert period_hash(native)==rs['nativeOrderedPeriodBitsSha256'];total_native+=len(native)
   alt=[]
   if altlane['status']=='RANKS_RETURNED':
    candidates=[rv for rv in rvs if rv.get('searchTermination') and rv['diagnostic'].get('pass')==passn and 'alternateRankOutcomes'in rv['diagnostic']];assert len(candidates)==1
    v=candidates[0]['diagnostic']
    assert v['alternateDiscoveryScoreEvidence']['originGridExecutionScopeSha256']==g['gridExecutionScopeSha256']
    for k,x in enumerate(v['alternateRankOutcomes'],1):
     s=x['aSealPayload'];assert H(s.encode())==x['aSealSha256'];s=json.loads(s);r=s['row'];assert s['rank']==k==x['rank'] and r==x['discoveryScore'] and r['usesHoldoutFlux'] is False and s['periodBits']==bits(x['trialPeriodDays'])
     raw=r['rawScore'];assert r['scoreStatus']=='FINITE_UNCENSORED_SCORE' and bits(raw)==r['rawScoreBits']
     alt.append((s['periodBits'],W*raw*raw))
    assert period_hash(alt)==rs['alternateOrderedPeriodBitsSha256'] and len(alt)==rs['alternateRequestedRanks'];total_alt+=len(alt)
   else:
    assert altlane['status']=='NOT_APPLICABLE_TO_NOMINATION_POLICY';skipped+=rs['alternateRequestedRanks']
   assert len({x[0]for x in native})==len(native) and len({x[0]for x in alt})==len(alt)
   out.append({'scope':scope,'pass':passn,'native_measured':len(native),'alternate_requested':rs['alternateRequestedRanks'],'alternate_measured':len(alt),'alternate_policy':altlane['status'],'alternate_skipped_not_zero':0 if alt else rs['alternateRequestedRanks'],'native_max_Q':max(x[1]for x in native),'alternate_max_Q':max(x[1]for x in alt) if alt else None,'same_exact_period_count':len(set(x[0]for x in native)&set(x[0]for x in alt)),'standard_grid_observed_max_Q':g['researchDiagonalWeightContrast']['maximumDiagonalContrastQ'],'coherent_local_separate_model':coherent if passn==1 else []})
assert (total_native,total_alt,skipped)==(36,56,3)
print(json.dumps({'plan_sha256':H((P/'RANK_PLAN.json').read_bytes()),'records':out,'native_measured':total_native,'alternate_measured':total_alt,'alternate_policy_skipped_not_zero':skipped,'whole_family_maximum':None,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True))
