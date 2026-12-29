#!/usr/bin/env python3
"""Bind every original direct fixed-B geometry for the two native public cases.
No B data opened here; no score-based selection, no invented rank seals."""
import hashlib,json,math,sys
from pathlib import Path
D=Path(__file__).resolve().parent;OLD=D.parent/'fixed-b-rank-lanes';sys.path.insert(0,str(OLD));from build_fixed_b_plan import ROOTS,H
old=(OLD/'B_RANK_PLAN.json').read_bytes();assert H(old)=='d5ec97f0c2883e122f128c47aa118cc56f24eb16ac696aea09fb57635a1f782a';p=json.loads(old)
rows=[]
for target,root in zip(p['targets'],ROOTS,strict=True):
 if not target['native_cadence_eligible']:continue
 raw=(root/'terminal-receipt.json').read_bytes();assert H(raw)==target['receipt_sha256'];r=json.loads(raw);revs=[]
 for path in root.glob('reviews/*/*.json'):
  b=path.read_bytes();assert H(b)==path.stem;revs.append((path.stem,json.loads(b)))
 groups={g['band']:g for g in r['completedGrids']};assert set(groups)=={'STANDARD','SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY','DENSE_PHASE_REVIEW_ONLY'}
 def geom(g):return tuple(g[k] for k in ('winnerPeriodDays','winnerEpochBtjd','winnerDurationHours'))
 def nominal(g):return (g.get('periodDays',g.get('trialPeriodDays')),g['epochBtjd'],g['durationHours'])
 def add(lane,box,origin,binding,scope,rawref=None):
  pp,ee,dd=box;assert all(math.isfinite(x)for x in box) and pp>0 and dd>0
  aliases=[{'lane':q['lane'],'rank':q['rank'],'seal_sha256':q['seal_sha256']}for q in target['ranks']if (q['periodDays'],q['epochBtjd'],q['durationHours'])==box]
  rows.append({'tic':target['tic'],'pass':1,'lane':lane,'periodDays':pp,'epochBtjd':ee,'durationHours':dd,'geometry_provenance_sha256':origin,'review_sha256':binding,'a_provenance_scope':scope,'raw_grid_or_coherent_identity_sha256':rawref,'prior_exact_rank_aliases':aliases,'B_input_sha256':target['B_fits_sha256']})
 mainsha,main=next((x,q['diagnostic'])for x,q in revs if 'alternateRankOutcomes' in q['diagnostic']);g=groups['STANDARD'];assert nominal(main['dominantTrial'])==geom(g)
 add('STANDARD_DIRECT',geom(g),g['orderedScoreReadback']['rawArchive']['identitySha256'],mainsha,'ORIGINAL_A_GRID_WINNER_MATCHED_TO_FIXED_B_REVIEW',g['spectrumIdentitySha256'])
 for lane in ['SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY']:
  g=groups[lane];h,q=next((h,x['diagnostic'])for h,x in revs if x.get('reviewLane')=='SHORT_PERIOD' and x['diagnostic']['spectrumIdentitySha256']==g['spectrumIdentitySha256']);assert nominal(q['dominantTrial'])==geom(g)
  assert not q['maskedHoldoutEvidence']['applied']
  add(lane,geom(g),g['orderedScoreReadback']['rawArchive']['identitySha256'],h,'ORIGINAL_A_GRID_WINNER_MATCHED_TO_FIXED_B_REVIEW',g['spectrumIdentitySha256'])
 for lane in ['DENSE_PHASE','COHERENT']:
  a_sha,a=next((h,x['diagnostic'])for h,x in revs if x.get('reviewLane')==lane+'_A_ONLY_NOMINATION');b_sha,b=next((h,x['diagnostic'])for h,x in revs if x.get('reviewLane')==lane+'_FIXED_B_REVIEW');assert b['nominationSha256']==a_sha and a['nominationUsesHoldoutFlux'] is False
  if lane=='DENSE_PHASE':g=groups['DENSE_PHASE_REVIEW_ONLY'];assert nominal(a)==geom(g) and a['spectrumIdentitySha256']==g['spectrumIdentitySha256'];ref=g['spectrumIdentitySha256']
  else:
   assert not b['heldout']['applied'];m=json.loads((root/'manifest.json').read_bytes());c=next(c for c in m['coherentOriginalGridRosters']if c['reviewReceiptSha256']==a_sha);assert H((root/c['path']).read_bytes())==c['sha256'];ref=c['sha256']
  add(lane+'_DIRECT',nominal(a),a_sha,b_sha,'ORIGINAL_A_ONLY_NOMINATION_RECEIPT_LINKED_TO_FIXED_B_REVIEW',ref)
assert len(rows)==10 and len({(r['tic'],r['lane'])for r in rows})==10
out={'scope':'ALL_VISITED_NATIVE_DIRECT_FIXED_A_B_GEOMETRIES_NOT_CALIBRATION','previous_rank_plan_sha256':H(old),'previous_Kotlin_rank_result_sha256':'eaf425ef5f82c837bc63e6d5bc78c35b6032c39646458cec98d5a73d5a8968fe','B_input_manifest_sha256':'4969cfffc612c1c6c5f13265b59e2c388fc45f25064e95d90cc19bccf742a606','model_specification':{'phases':p['phase_order'],'models':p['models'],'exposure_days':p['exposure_days']},'policy':'All actual direct standard/short/ultra/dense/coherent geometries, no selection based on B, no refit of timing, exact aliases only reused, grouped legacy excluded as before. Original B verdicts unchanged. No probability or promotion. Development pilot, not independent validation.','rows':sorted(rows,key=lambda x:(x['tic'],x['lane'])),'fap':None,'protected_access':False}
b=(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+'\n').encode();f=D/'DIRECT_PLAN.json';assert not f.exists();f.write_bytes(b);print(H(b),'alias counts',sum(bool(r['prior_exact_rank_aliases'])for r in rows))
