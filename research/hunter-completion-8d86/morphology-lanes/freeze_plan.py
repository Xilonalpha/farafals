"""Freeze every already sealed A clock and direct worker geometry, including legacy grouping."""
import hashlib,json,sys
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
rankraw=(here.parent/'fixed-b-rank-lanes/B_RANK_PLAN.json').read_bytes();assert H(rankraw)=='d5ec97f0c2883e122f128c47aa118cc56f24eb16ac696aea09fb57635a1f782a'
directraw=(here.parent/'fixed-b-direct-lanes/DIRECT_PLAN.json').read_bytes();assert H(directraw)=='733077dfe352c131fb325c62f9b72b3fb13c4f4c2afe8c0f9c0d2f250f7a93ba'
rp=json.loads(rankraw);dp=json.loads(directraw)
roots=['public-terminal-audit/actual-52339825259','public-regression-231717326/actual-52347294161','public-regression-toi270/actual-52355857752']
def geometry(b):return [b.get('periodDays',b.get('trialPeriodDays',b.get('period'))),b.get('epochBtjd',b.get('epoch')),b.get('durationHours',b.get('duration'))]
def readrev(root,sha):
 p=next(root.glob('reviews/*/'+sha+'.json'));b=p.read_bytes();assert H(b)==sha
 r=json.loads(b);d=r['diagnostic']
 if r.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW':
  assert H(d['candidateRawJson'].encode())==d['candidateBytesSha256'];d=json.loads(d['candidateRawJson'])
 return r,d
rows=[];inputs=[]
for rt,t in zip(roots,rp['targets'],strict=True):
 root=base/rt/'terminal-output/custody';raw=(root/'terminal-receipt.json').read_bytes();assert H(raw)==t['receipt_sha256'];r=json.loads(raw)
 f={p['lane']:dict(sector=p['sector'],digest=p['sha256'],rawRows=p['rawCadences'],retained=p['retainedCadences'],trend=p['photometricProvenance']['trendPolicy']) for p in r['verifiedProducts']}
 mask=[l['detail'] for l in r['analysisLaneTrace']['lanes'] if l['lane']=='RESIDUAL_CONTINUATION' and l.get('detail',{}).get('mask')]
 assert len(mask)==(1 if t['tic']==231717326 else 0)
 inputs.append(dict(tic=t['tic'],root=rt,receipt_sha256=H(raw),products=f,mask=mask[0] if mask else None))
 def add(lane,pn,g,sha,expected,rank=None,seal=None,measured=None):
  assert len(g)==3 and all(isinstance(z,(int,float)) for z in g) and all(type(z)==bool for z in expected)
  rows.append(dict(tic=t['tic'],lane=lane,pass_number=pn,rank=rank,geometry=g,review_sha256=sha,seal_sha256=seal,worker_veto=expected,worker_measured=measured))
 for x in t['ranks']:
  rev,d=readrev(root,x['review_sha256']);rs=d['astropyBls']['trialOutcomes'] if x['lane']=='NATIVE' else d['alternateRankOutcomes'];y=next(q for q in rs if q['rank']==x['rank']);b=y['box']
  assert geometry(b)==[x['periodDays'],x['epochBtjd'],x['durationHours']] and H(y['aSealPayload'].encode())==x['seal_sha256']
  add(x['lane'],x['pass'],geometry(b),x['review_sha256'],[b['A_morphologyPass'],b['B_morphologyPass']],x['rank'],x['seal_sha256'])
 for x in dp['rows']:
  if x['tic']!=t['tic']:continue
  rev,d=readrev(root,x['review_sha256']);g=[x['periodDays'],x['epochBtjd'],x['durationHours']];lane=x['lane']
  if lane=='STANDARD_DIRECT':v=d['dominantFixedBReview'];assert geometry(d['dominantTrial'])==g
  elif lane in ('SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY'):v=d;assert geometry(d['dominantTrial'])==g
  else:
   n_rev,n=readrev(root,x['geometry_provenance_sha256']);assert geometry(n)==g and d['nominationSha256']==x['geometry_provenance_sha256']
   v=dict(A_morphologyPass=(n if lane=='COHERENT_DIRECT' else d)['A_morphologyPass'],B_morphologyPass=d['B_morphologyPass'])
  add(lane,x['pass'],g,x['review_sha256'],[v['A_morphologyPass'],v['B_morphologyPass']],seal=x['geometry_provenance_sha256'])
 if t['tic']==231717326:
  # Extra standard direct clocks not part of the 10 native direct roster.
  for p in root.glob('reviews/*/*.json'):
   r,d=readrev(root,p.stem)
   if r.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW':
    add('STANDARD_DIRECT',1,geometry(d),p.stem,[True,True],measured=[d['A_oddEven'],d['A_secondary'],d['B_oddEven'],d['B_secondary']])
   elif 'alternateRankOutcomes' in d:
    v=d['dominantFixedBReview'];add('STANDARD_DIRECT',2,geometry(d['dominantTrial']),p.stem,[v['A_morphologyPass'],v['B_morphologyPass']])
assert len(rows)==140 and len({(x['tic'],x['pass_number'],x['lane'],x['rank']) for x in rows})==140
result=dict(scope='ACTUAL_A_FROZEN_MORPHOLOGY_ALL_VISITED_RANKS_AND_DIRECT_CLOCKS_NOT_FAP',source_commit='004540b223d7a3ff6ee79613a7b3294c53f46d58',engine_sha256='53b26fec27528a20370b86dc8141771f5e0aeec217c3792c4473f1f1af9f0f3b',policy_git_blob='e133e5e7ffbc73472ee846c29c455804723a16be',rank_plan_sha256=H(rankraw),direct_plan_sha256=H(directraw),inputs=inputs,rows=rows,calibrationEligible=False,protectedAccess=False,fap=None)
out=here/'PLAN.json'; assert not out.exists();out.write_text(json.dumps(result,sort_keys=True,indent=2,allow_nan=False)+'\n');print(H(out.read_bytes()))
