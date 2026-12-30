"""Reconcile the fixed-A, actual B gate for every reached rank; aggregate only."""
import collections as C, hashlib, json, pathlib,struct,zipfile
P=pathlib.Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
bits=lambda x:str(struct.unpack('>q',struct.pack('>d',x))[0])
plan=json.loads((P/'B_GATE_PLAN.json').read_bytes());p=P/'public-terminal-worker-52842120499.zip';assert H(p.read_bytes())==plan['artifact_sha256']
def status(n,s,controls):
 if max(h for n,h in controls)>0:return 'CONTROL_ALERT'
 if any(n==0 for n,h in controls):return 'CONTROL_UNCOVERED'
 if s==0:return 'NOT_RECOVERED'
 if s<n:return 'PARTIAL'
 if s==1:return 'ONE_EVENT'
 return 'REPEATED'
# Deliberately keep primary coverage variable separate from comprehensions.
out=[];total=C.Counter()
with zipfile.ZipFile(p) as z:
 for name in sorted(x for x in z.namelist() if '/reviews/' in x):
  b=z.read(name);assert H(b)==pathlib.Path(name).stem;r=json.loads(b);d=r['diagnostic']
  if 'candidateRawJson' in d:
   raw=d['candidateRawJson'];assert H(raw.encode())==d['candidateBytesSha256'];d=json.loads(raw);passn=1;context='PREHISTORY_CANDIDATE_RAW_NOT_ALERT'
  else:passn=d.get('pass');context=r.get('searchTermination')
  for lane in ['NATIVE','ALTERNATE']:
   if lane=='NATIVE':
    if 'astropyBls' not in d:continue
    rows=d['astropyBls']['trialOutcomes'];e=d['astropyBls']['discoveryScoreEvidence']
   else:
    if 'alternateRankOutcomes' not in d:continue
    rows=d['alternateRankOutcomes'];e=d['alternateDiscoveryScoreEvidence']
   counts=C.Counter();phasehits=C.Counter();phasecoverage=C.Counter();morph=C.Counter();ordered=[]
   assert len(rows)==e['returnedRanks']==e['requestedRanks']
   for k,x in enumerate(rows,1):
    raw=x['aSealPayload'];assert H(raw.encode())==x['aSealSha256'];s=json.loads(raw);g=s['row']['geometry'];assert s['rank']==x['rank']==k and s['row']==x['discoveryScore'] and s['row']['usesHoldoutFlux'] is False
    assert s['periodBits']==bits(x['trialPeriodDays'])==bits(g['periodDays']);ordered.append(s['periodBits'])
    assert x['holdoutEvaluation']=='RETURNED_FIXED_A_BOX';v=x['box'];assert v['epochBtjd']==g['epochBtjd'] and v['durationHours']==g['durationHours'];assert v.get('periodDays',v.get('trialPeriodDays'))==g['periodDays']
    phases=v['B_gateWindowEvidence']['phases'];assert [q['percent'] for q in phases]==[0,25,50,75]
    for q in phases:
     if q['status']=='UNAVAILABLE_NO_GATE_OPERANDS':
      assert q['gateCovered']==q['gateSupported']==0 and 'operandsSha256' not in q
      counts['UNAVAILABLE_PHASE_RECEIPTS']+=1
      continue
     assert q['status']=='ACTUAL_GATE_OPERANDS_DIGEST' and len(q['operandsSha256'])==64
     assert 0<=q['gateSupported']<=q['gateCovered']<=q['allEventsIncludingSingletons']
     assert q['finiteConditionalRatios']+q['nonrepresentableConditionalRatios']<=q['allEventsIncludingSingletons']
    n,sup=phases[0]['gateCovered'],phases[0]['gateSupported'];controls=[(q['gateCovered'],q['gateSupported'])for q in phases[1:]]
    expected=status(n,sup,controls);actual=v.get('fixedBStatus',v.get('holdoutStatus'));assert expected==actual,(expected,actual,n,sup,controls)
    assert n==v.get('coveredB',v.get('holdoutCovered')) and sup==v.get('supportedB',v.get('holdoutSupported')) and max(h for _,h in controls)==v.get('controlB',v.get('holdoutControlHits'))
    assert v['B_phaseControls']==[{'percent':q['percent'],'covered':q['gateCovered'],'hits':q['gateSupported']} for q in phases[1:]]
    counts[actual]+=1;counts['ALL_PRIMARY_SUPPORTED_AT_LEAST_TWO']+=int(n>=2 and sup==n);counts['COMPLETE_PRIMARY_BUT_CONTROL_ALERT']+=int(n>=2 and sup==n and actual=='CONTROL_ALERT')
    counts['REPEATED_AND_BOTH_MORPH_PASS']+=int(actual=='REPEATED' and v['A_morphologyPass'] and v['B_morphologyPass'])
    counts['CONTROL_ALERT_AND_BOTH_MORPH_PASS']+=int(actual=='CONTROL_ALERT' and v['A_morphologyPass'] and v['B_morphologyPass'])
    for q in phases[1:]:
     phasehits[str(q['percent'])]+=int(q['gateSupported']>0);phasecoverage[str(q['percent'])]+=int(q['gateCovered']>0)
    morph[f"A_{v['A_morphologyPass']}_B_{v['B_morphologyPass']}"]+=1
   assert H('\n'.join(ordered).encode())==e['orderedRequestedPeriodBitsSha256']
   total.update(counts);out.append({'campaign':r['campaign'],'pass':passn,'lane':lane,'actual_context':context,'ranks':len(rows),'counts':dict(counts),'control_phase_ranks_with_hit':dict(phasehits),'control_phase_ranks_covered':dict(phasecoverage),'morphology':dict(morph)})
assert sum(x['ranks'] for x in out)==92
print(json.dumps({'plan_sha256':H((P/'B_GATE_PLAN.json').read_bytes()),'rank_status_reconciled':92,'phase_receipts_reconciled':368,'phase_digest_present':364,'phase_receipts_unavailable':4,'per_lane':out,'aggregate_descriptive_counts':dict(total),'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'independent_samples':False,'production_changes':False},indent=2,sort_keys=True))
