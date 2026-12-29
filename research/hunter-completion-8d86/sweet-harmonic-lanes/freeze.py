from pathlib import Path
import hashlib,json
D=Path(__file__).resolve().parent; ROOT=D.parent.parent; sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest()
raw=json.loads((D.parent/'mono-screen-lane/INPUTS.json').read_text()); inputs={(v['tic'],v['sector']):v for v in raw['inputs']}; rows=[]; duplicates=[]
for tic,base,run,prefix in [(231717326,'public-regression-231717326','actual-52347294161','6820980'),(259377017,'public-regression-toi270','actual-52355857752','e02819'),(259377017,'public-regression-toi270','actual-52355857752','2dab3d')]:
 p=ROOT/base/run/'terminal-output/custody'; f=next((p/'reviews').rglob(prefix+'*.json')); assert f.stem==sha(f); terminal=p/'terminal-receipt.json'; o=json.loads(terminal.read_text()); x=json.loads(f.read_text())['diagnostic']
 if tic==231717326:
  candidate=x['candidateRawJson'];assert hashlib.sha256(candidate.encode()).hexdigest()==x['candidateBytesSha256']; c=json.loads(candidate);g=[c[k] for k in ('period','epoch','duration')]; w=c['transitWindowEvidence']; sweet=w['crossTrendEvidence']['sweetReview']; harm=w['fixedBoxHarmonicReview']; path='candidateRawJson/transitWindowEvidence';
 elif prefix=='e02819':
  g=[x['dominantTrial'][k] for k in ('trialPeriodDays','epochBtjd','durationHours')];w=x['transitWindowEvidence'];sweet=w['crossTrendEvidence']['sweetReview'];harm=w['fixedBoxHarmonicReview']; path='transitWindowEvidence'; duplicates.append({'receipt':sha(f),'review':x['shortPeriodReview']['crossTrendEvidence']['sweetReview'],'geometry':[x['shortPeriodReview']['dominantTrial'][k] for k in ('trialPeriodDays','epochBtjd','durationHours')]})
 else:
  g=[x['dominantTrial'][k] for k in ('trialPeriodDays','epochBtjd','durationHours')];sweet=x['crossTrendEvidence']['sweetReview'];harm=None;path='direct_short_review'
 for side in ('A','B'):
  entry=sweet[side][0]; assert entry['status']=='EVALUATED';meta=inputs[tic,entry['sector']];assert meta['digest']==entry['fitsSha256']; b=D.parent/'mono-screen-lane'/meta['filename'];assert sha(b)==meta['input_sha256'];assert meta['receipt_sha256']==sha(terminal)
  h=harm[side][0]['fit'] if harm is not None else None
  rows.append({'tic':tic,'side':side,'sector':entry['sector'],'geometry':g,'review':str(f.relative_to(ROOT)),'review_sha':sha(f),'terminal_sha':sha(terminal),'input':str(b.relative_to(ROOT)),'input_sha':sha(b),'FITS_sha':entry['fitsSha256'],'expected_sweet':entry['fits'],'expected_harmonic':h,'harmonic_scope':harm['status'] if harm is not None else 'NOT_IN_ARCHIVED_SHORT_ROUTE','receipt_path':path})
assert duplicates[0]['geometry']==rows[-1]['geometry']
for side in ('A','B'):
 assert duplicates[0]['review'][side][0]['fits']==next(r['expected_sweet'] for r in rows[-2:] if r['side']==side)
plan={'scope':'ACTUAL_REACHED_RAW_PDCSAP_MODEL_CONTRAST_LANES_NOT_FAP','sourceBlobs':{'HunterSweetReview.kt':'6a30f169528594a94912169204ff5c19b81eae66','HunterFixedBoxHarmonicReview.kt':'dc6f6ccca4bd7c3c3494deb8f9c8ad6dd0a1cca3'},'protectedAccess':False,'rows':rows,'duplicate_short_receipt':duplicates,'fap':None}
(D/'PLAN.json').write_text(json.dumps(plan,sort_keys=True,indent=2)+'\n');print(sha(D/'PLAN.json'),len(rows))
