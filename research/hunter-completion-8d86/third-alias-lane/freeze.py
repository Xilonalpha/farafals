"""Freeze actual reached third-alias calls, explicitly retain one skipped standard gate."""
import hashlib,json
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
old=(here.parent/'morphology-lanes/INPUTS.json').read_bytes();assert H(old)=='d80b6a1770a0fe2e043f2489e23ec2dea9591f4786bf1d19fdd52a45b3b25d29';p=json.loads(old)
kraw=(here.parent/'morphology-lanes/KOTLIN.json').read_bytes();assert H(kraw)=='b403c97d9f54184ec2dbe5097013383493a0cfe5a638fa211494a6e27e788cb9';k=json.loads(kraw)
rows=[]
for q in p['inputs']:
 root=base/q['root']/'terminal-output/custody';raw=(root/'terminal-receipt.json').read_bytes();assert H(raw)==q['receipt_sha256'];r=json.loads(raw);tic=q['tic']
 for l in r['analysisLaneTrace']['lanes']:
  d=l.get('detail') or {}
  if l['lane']=='STANDARD_FIXED_B_AND_MORPHOLOGY' and l['status']=='NUMERICAL_GATE_RETURNED':
   x=next(x for x in p['rows'] if x['tic']==tic and x['lane']=='STANDARD_DIRECT' and x['pass_number']==l['pass'])
   rows.append(dict(tic=tic,pass_number=l['pass'],lane='STANDARD_DIRECT',geometry=x['geometry'],depth=d['primaryDepthPpm']/1e6,reached=d['thirdAliasEvaluationReached'],worker_result=d['thirdAliasConflictResult'],receipt_sha256=H(raw),review_sha256=x['review_sha256']))
 for path in root.glob('reviews/*/*.json'):
  b=path.read_bytes();assert H(b)==path.stem;r0=json.loads(b);d=r0['diagnostic']
  if r0.get('reviewLane')=='COHERENT_FIXED_B_REVIEW':
   np=next(root.glob('reviews/*/'+d['nominationSha256']+'.json'));a=np.read_bytes();assert H(a)==np.stem;v=json.loads(a)['diagnostic']
   assert v['nominationUsesHoldoutFlux'] is False
   rows.append(dict(tic=tic,pass_number=1,lane='COHERENT_DIRECT',geometry=[v['periodDays'],v['epochBtjd'],v['durationHours']],depth=v['depthPpm']/1e6,reached=True,worker_result=d['thirdAliasConflict'],receipt_sha256=H(raw),review_sha256=path.stem,nomination_sha256=np.stem))
assert len(rows)==4 and sum(r['reached'] for r in rows)==3 and all(r['worker_result'] is False for r in rows if r['reached'])
series=[]
for r in rows:
 if not r['reached']:continue
 for side in ('FITS_A','FITS_B'):
  x=next(x for x in k['inputs'] if (x['tic'],x['pass'],x['side'])==(r['tic'],r['pass_number'],side));series.append(x)
out=dict(scope='ACTUAL_THIRD_ALIAS_SHORT_CIRCUIT_AND_COUNTERFACTUAL_OFFSETS_NOT_FAP',source_commit='bc52c2fb786a62cb09e96e7bc8c07284e76cd484',original_git_blobs={'HunterThirdAlias.kt':'24501b9457225f40ede013129dc1470a8540f396','TransitShape.kt':'325d7841f1b8358905bfb99edd4c8d2a358a8c20','HunterResiduals.kt':'3092c48b66071a314d7f2709732da6948956d6e4','PlanetHunterPolicy.kt':'e133e5e7ffbc73472ee846c29c455804723a16be'},engine_sha256='53b26fec27528a20370b86dc8141771f5e0aeec217c3792c4473f1f1af9f0f3b',morphology_receipt_sha256=H(kraw),rows=rows,series=series,calibrationEligible=False,protectedAccess=False,fap=None)
q=here/'PLAN.json';assert not q.exists();q.write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+'\n');print(H(q.read_bytes()))
