#!/usr/bin/env python3
"""Freeze all existing native-cadence A seals before loading any B photometry."""
from pathlib import Path
import hashlib,json,struct,sys,math
HERE=Path(__file__).resolve().parent
H=lambda b:hashlib.sha256(b).hexdigest()
BASE=HERE.parent.parent
ROOTS=[BASE/'public-terminal-audit/actual-52339825259/terminal-output/custody',BASE/'public-regression-231717326/actual-52347294161/terminal-output/custody',BASE/'public-regression-toi270/actual-52355857752/terminal-output/custody']
# All three already-authorized public permanent worker regressions. No new targets or clocks.
SOURCES={'HunterCorrelatedTransitDiagnostic.kt':'c781336f584b8aaa27ba165369aac5899eb5fd3236d6c55f61104231c8ea7494','HunterJointTransitDiagnostic.kt':'b2975213a75a6f436ae3b553081758b03cfae359be3083d954867b21dfbab6a2','ExactRawFitsCadence.kt':'6203d17c606d2038e7c487f6f56910553a7918bdcd17b6cb2b744aef9becd0d7'}

def build():
 targets=[]
 for root in ROOTS:
  raw=(root/'terminal-receipt.json').read_bytes();r=json.loads(raw);m=json.loads((root/'manifest.json').read_bytes());assert m['terminalReceiptSha256']==H(raw)
  b=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B'); a=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_A')
  native=a['rawCadences']==a['retainedCadences'] and b['rawCadences']==b['retainedCadences'] and b['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS'
  rows=[]
  for path in root.glob('reviews/*/*.json'):
   data=path.read_bytes();assert H(data)==path.stem;review=json.loads(data);d=review['diagnostic']
   if review.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW':
    z=d['candidateRawJson'];assert H(z.encode())==d['candidateBytesSha256'];d=json.loads(z)
   if 'astropyBls' not in d:continue
   pn=d.get('pass',d.get('searchPass'));assert type(pn)==int
   for lane,rs in [('NATIVE',d['astropyBls']['trialOutcomes']),('KOTLIN_ALTERNATE',d.get('alternateRankOutcomes',[]))]:
    for x in rs:
     seal=x['aSealPayload'];assert H(seal.encode())==x['aSealSha256'];s=json.loads(seal);assert s['row']==x['discoveryScore'] and s['identity']==x['rankJournalIdentitySha256'] and s['stage']=='A' and s['rank']==x['rank'] and s['row']['usesHoldoutFlux'] is False
     assert struct.unpack('>d',struct.pack('>q',int(s['periodBits'])))[0]==x['trialPeriodDays']
     g=s['row'].get('geometry');assert g is not None and g['periodDays']==x['trialPeriodDays']
     assert all(math.isfinite(g[k]) for k in ['periodDays','epochBtjd','durationHours'])
     rows.append({'pass':pn,'lane':lane,'rank':x['rank'],'seal_sha256':x['aSealSha256'],'rank_roster':s['identity'],'review_sha256':path.stem,'periodDays':g['periodDays'],'epochBtjd':g['epochBtjd'],'durationHours':g['durationHours'],'usesHoldoutFlux':False})
  rows.sort(key=lambda x:(x['pass'],x['lane'],x['rank']));assert len({(x['pass'],x['lane'],x['rank']) for x in rows})==len(rows)
  targets.append({'tic':r['tic'],'campaign':r['campaign'],'receipt_sha256':H(raw),'A_fits_sha256':a['sha256'],'B_fits_sha256':b['sha256'],'B_rows':b['retainedCadences'],'native_cadence_eligible':native,'admission':'ORIGINAL_NATIVE_120S' if native else 'GROUPED_LEGACY_EXPOSURE_NOT_EQUIVALENT_NO_NEW_GLs','ranks':rows})
 assert [len(x['ranks']) for x in targets]==[36,27,65]
 result={'scope':'ACTUAL_PUBLIC_A_FROZEN_RANK_ROSTERS_NEW_CONDITIONAL_B_EVIDENCE_NOT_CALIBRATION','purpose':'Calculate complete joint five-phase continuous B evidence for every archived sealed A rank with native 120s rows; no selection on B, no period/epoch/duration re-fit, no worker changes, no new control threshold. The 27 grouped-legacy ranks are not silently treated as 120s exposures. Every eligible row/model returned or unavailable; preserve original verdicts separately. Three public development hosts only, neither independent controls nor a calibrated family.', 'phase_order':[0,.125,.25,.5,.75], 'models':[[0,.02],[.0004,.02],[.001,.08]],'exposure_days':120/86400,'source_sha256':SOURCES,'targets':targets,'protected_access':False,'fap':None}
 return result
if not __debug__:raise RuntimeError('Assertions required')
if __name__=='__main__':
 raw=(json.dumps(build(),sort_keys=True,indent=2,allow_nan=False)+'\n').encode();out=HERE/'B_RANK_PLAN.json';assert not out.exists();out.write_bytes(raw);print(H(raw))
