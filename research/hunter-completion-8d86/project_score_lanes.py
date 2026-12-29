"""Project only verified observed local score envelopes from actual custody.
No pooled numeric maximum, no rank across different targets/campaigns, and no FAP.
Signed-zero/structural absence/unknown stay separate; raw score aliases not duplicated.
"""
import json,sys,struct,math,hashlib,pathlib
from audit_full_receipt import audit
if not __debug__: raise RuntimeError('Assertions required')
H=lambda b:hashlib.sha256(b).hexdigest()
def read(p):return json.loads(p.read_bytes())
def numbits(n):return struct.unpack('>d',struct.pack('>q',int(n)))[0]
def project(root):
 root=pathlib.Path(root);m=read(root/'manifest.json');r=read(root/'terminal-receipt.json');tic=r['tic'];checked=audit(root,tic);assert checked['receipt']==H((root/'terminal-receipt.json').read_bytes())
 raw=[];provenance={};native_maps={};alt_maps={};coherent_maps={}
 def add(lane,passn,identity,points,finite,absent,unknown,score,evidence):
  assert all(type(x)==int and x>=0 for x in (points,finite,absent,unknown)) and finite+absent+unknown==points
  if score is not None:assert math.isfinite(score) and score>=0 and finite>0 and unknown==0
  status='OBSERVED_LOCAL_FINITE_MAX' if score is not None else 'STRUCTURAL_NO_ESTIMABLE_WINDOW' if finite==0 and unknown==0 else 'UNAVAILABLE_OR_INCOMPLETE'
  raw.append(dict(passNumber=passn,lane=lane,identity=identity,points=points,finite=finite,structuralAbsent=absent,unresolved=unknown,localMaximum=score,status=status,evidence=evidence))
 for p in r['completedGrids']:
  c=p['windowCountCheckpointEvidence'];n=p['requestedGridPoints'];maxv=p['maximumBlsSignalResidue'];finite=c['positiveFiniteOrdinals']+c['estimableZeroOrdinals'];absent=c['noEstimableWindowOrdinals'];unknown=n-finite-absent
  add(p['band'],p['pass'],p['statisticId']+'|'+p['algorithmRevision']+'|'+p['weightingMode'],n,finite,absent,unknown,maxv if finite and not unknown else None,p['orderedScoreReadback']['rawArchive']['identitySha256'])
  raw[-1]['gridConfiguration']={k:p.get(k) for k in ('minimumDays','maximumDays','phaseBins','maxWidthBins','requestedGridPoints','gridExecutionScopeSha256')}
  raw[-1]['gridConfiguration']['discoveryGridInputSha256']=p['gridExecutionScope']['discoveryGridInputSha256']
  raw[-1]['gridConfiguration']['validationSeriesIdentitySha256']=p['gridExecutionScope']['validationSeriesIdentitySha256']
  raw[-1]['gridConfiguration']['appliedMaskSequenceSha256']=p['gridExecutionScope']['appliedMaskSequenceSha256']
  raw[-1]['ordinalScoreSha256']=p['orderedScoreReadback']['ordinalScoreSha256']
 for path in root.glob('reviews/*/*.json'):
  q=read(path);assert H(path.read_bytes())==path.stem;d=q.get('diagnostic',{});p=d.get('pass',q.get('reviewPass'))
  if q.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW':
   x=d['candidateRawJson'];assert H(x.encode())==d['candidateBytesSha256'];d=json.loads(x);p=d['searchPass']
  v=d.get('astropyBls',{}).get('discoveryScoreEvidence');
  if v is not None:
   assert type(p)==int and v['rankJournalIdentitySha256'] not in native_maps
   native_maps[v['rankJournalIdentitySha256']]=(p,path.stem,v)
  v=d.get('alternateDiscoveryScoreEvidence')
  if v is not None:
   assert type(p)==int and v['rankJournalIdentitySha256'] not in alt_maps
   vals=[];absent=unknown=0;rows=d['alternateRankOutcomes'];assert len(rows)==v['requestedRanks']==v['returnedRanks']
   for q2 in rows:
    assert H(q2['aSealPayload'].encode())==q2['aSealSha256'];x=q2['discoveryScore'];assert x['usesHoldoutFlux'] is False
    st=x['scoreStatus']; z=x.get('rawScore')
    if st=='FINITE_UNCENSORED_SCORE':assert z==numbits(x['rawScoreBits']);vals.append(z)
    elif st=='NO_ESTIMABLE_WINDOW':absent+=1
    else:unknown+=1
   n=len(rows);assert len(vals)==v['finiteRawScoreRanks'];assert len(vals)+absent+unknown==n
   if vals and not unknown:assert len(v['observedWeightingLaneMaxima'])==1 and max(vals)==v['observedWeightingLaneMaxima'][0]['observedMaximumRawScore']
   add('ALTERNATE_REFIT',p,v['lane']+'|'+(v['observedWeightingLaneMaxima'][0]['weightingMode'] if vals and len(v['observedWeightingLaneMaxima'])==1 else 'UNRESOLVED'),n,len(vals),absent,unknown,max(vals) if vals and not unknown else None,path.stem)
   raw[-1]['rankConfiguration']={k:v.get(k) for k in ('rankJournalIdentitySha256','discoveryRankPlanIdentitySha256','orderedRequestedPeriodBitsSha256','originGridInputSha256','originGridExecutionScopeSha256','originGridOrdinalScoreSha256')}
   alt_maps[v['rankJournalIdentitySha256']]=p
  if q.get('reviewLane')=='COHERENT_A_ONLY_NOMINATION':coherent_maps[path.stem]=(q['reviewPass'],d)
 for j in m.get('nativeStatusRosters',[]):
  rid=j['rankJournalIdentitySha256'];p,e,v=native_maps.pop(rid); vals=[];absent=unknown=0
  for row in j['sidecars']:
   z=read(root/row['path']); assert z['rankJournalIdentitySha256']==rid and z['legacyParity'] is True
   if z['rawScoreBits'] is not None:
    assert z['originalRawWords']==z['legacyRawWords'] and z['rawScoreBits']==z['originalRawWords'][0]; vals.append(numbits(z['rawScoreBits']))
   elif z['status'] in ('NO_ESTIMABLE_WINDOW','NO_DIP_ELIGIBLE_WINDOW'):absent+=1
   else:unknown+=1
  assert len(vals)==j['measuredRanks']==v['finiteRawScoreRanks'] and unknown==j['unresolvedRanks']
  if vals and not unknown:assert len(v['observedWeightingLaneMaxima'])==1 and max(vals)==v['observedWeightingLaneMaxima'][0]['observedMaximumRawScore']
  add('ASTROPY_REFIT',p,v['lane']+'|'+(v['observedWeightingLaneMaxima'][0]['weightingMode'] if vals and len(v['observedWeightingLaneMaxima'])==1 else 'UNRESOLVED'),j['requestedRanks'],len(vals),absent,unknown,max(vals) if vals and not unknown else None,e)
  raw[-1]['rankConfiguration']={k:j.get(k) for k in ('abiSha256','preparedInputSha256','rankJournalIdentitySha256','discoveryRankPlanIdentitySha256','orderedRequestedPeriodBitsSha256')}
 assert not native_maps
 for c in m.get('coherentOriginalGridRosters',[]):
  e=c['reviewReceiptSha256'];p,d=coherent_maps.pop(e);b=(root/c['path']).read_bytes();assert H(b)==c['sha256'];magic,n,k,origin,f0,df=struct.unpack('>4siiddd',b[:36]);w=list(struct.iter_unpack('>dqq',b[36+8*k:]));assert magic==b'COH1' and len(w)==n
  finite=sum(f for v,f,u in w);unknown=sum(u for v,f,u in w);points=n*k*512;absent=points-finite-unknown;score=max(v for v,f,u in w) if finite and not unknown else None
  assert score==c['maximum'];add('COHERENT_A_ONLY_NOMINATION',p,d['rawScoreLane'],points,finite,absent,unknown,score,e)
  raw[-1]['coherentConfiguration']=dict(frequencies=n,durations=list(struct.unpack('>'+str(k)+'d',b[36:36+8*k])),origin=origin,firstFrequency=f0,frequencyStep=df,rawArchiveSHA=c['sha256'])
 assert not coherent_maps
 mapped={ (x['passNumber'],x['lane']) for x in raw};assert len(mapped)==len(raw)
 # Route statuses are actual trace, not inferred structural zeros. Aliases of
 # grid receipts are not independent score lanes; B/vetting decisions are not
 # transformed into invented score values. Keep unapproved route unresolved.
 routes=[]
 for z in r['analysisLaneTrace']['lanes']:
  k=(z['pass'],z['lane']);st=z['status'];scope='OBSERVED_SCORE_ENVELOPE' if k in mapped else 'ACTUAL_DECLARED_ROUTE_NOT_A_RANK_VALUE';routes.append(dict(passNumber=k[0],lane=k[1],status=st,scope=scope))
 endpoint=r['terminalFamilyEndpoint'];assert endpoint['completeFamilyMaximum'] is None and not endpoint['calibrationEligible']
 return dict(tic=tic,campaign=r['campaign'],terminalSHA=checked['receipt'],ranges=sorted(raw,key=lambda x:(x['passNumber'],x['lane'])),routes=routes,workerDecision=r['workerScientificDecision'],unresolvedTerminalReasons=endpoint['reasons'],completeFamilyMaximum=None,globalRank=None,FAP=None,calibrationEligible=False)
if __name__=='__main__':print(json.dumps(dict(scope='ACTUAL_VERIFIED_OBSERVED_LOCAL_ENVELOPES_NOT_CERTIFIED_HETEROGENEOUS_FAMILY',targets=[project(x)for x in sys.argv[1:]],rankableFamilyCount=0,certifiedIndependentNullUnits=0),indent=2,allow_nan=False))
