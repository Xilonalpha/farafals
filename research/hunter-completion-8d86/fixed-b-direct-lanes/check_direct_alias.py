#!/usr/bin/env python3
"""Measured B gate and nominal geometric relation of the original TOI270 short alias.
Not a new ephemeris fit, significance rule, planet confirmation or FAP."""
from pathlib import Path
import hashlib,json,math,sys
import numpy as np
D=Path(__file__).resolve().parent;OLD=D.parent/'fixed-b-rank-lanes';sys.path.insert(0,str(OLD));from verify_fixed_b_rank_evidence import data
sys.path.insert(0,str(D.parent/'exactrepo/research/hunter-replay-741'));from physical import sector
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(D/'DIRECT_PLAN.json').read_bytes();assert H(raw)=='733077dfe352c131fb325c62f9b72b3fb13c4f4c2afe8c0f9c0d2f250f7a93ba'
p=json.loads(raw);q={x['lane']:x for x in p['rows']if x['tic']==259377017}
root=D.parent.parent/'public-regression-toi270/actual-52355857752/terminal-output/custody'
rev={x.stem:json.loads(x.read_bytes())['diagnostic'] for x in root.glob('reviews/*/*.json') if H(x.read_bytes())==x.stem}
b=data[259377017];t=b[0];primary=q['STANDARD_DIRECT'];short=q['SHORT_REVIEW_ONLY'];a=math.ceil((t[0]-primary['epochBtjd'])/primary['periodDays']);z=math.floor((t[-1]-primary['epochBtjd'])/primary['periodDays']);offsets=[]
for j in range(a,z+1):
 c=primary['epochBtjd']+j*primary['periodDays'];u=round((c-short['epochBtjd'])/short['periodDays']);delta=c-(short['epochBtjd']+u*short['periodDays']);offsets.append(delta*1440)
# Standard and short B discrete gate reviewed on exact original B, original box depths.
res=[]
for lane in ['STANDARD_DIRECT','SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY']:
 point=q[lane];r=rev[point['review_sha256']];clock=r['dominantTrial'];box=dict(periodDays=clock['trialPeriodDays'],epochBtjd=clock['epochBtjd'],durationHours=clock['durationHours'],depthPpm=clock['depthPpm']);counts=[sector(b,box,phase)for phase in (0,.25,.5,.75)]
 if lane=='STANDARD_DIRECT':expected=r['dominantFixedBReview'];status=expected['status'];assert counts[0]==(expected['covered'],expected['supported']) and max(x[1]for x in counts[1:])==expected['control']
 else:status=r['holdoutStatus'];assert counts[0]==(r['holdoutCovered'],r['holdoutSupported']) and max(x[1]for x in counts[1:])==r['holdoutControlHits']
 res.append({'lane':lane,'original_A_fixed_period_days':box['periodDays'],'original_B_gate_status':status,'B_phase_covered_supported':counts})
print(json.dumps({'scope':'ORIGINAL_A_CLOCKS_B_ALIAS_GEOMETRY_NOT_NEW_DETECTION','standard_to_short_period_ratio':primary['periodDays']/short['periodDays'],'nominal_standard_centers_inside_B_hull':len(offsets),'short_center_offset_minutes_range':[min(offsets),max(offsets)],'nominal_box_half_sum_durations_minutes':(primary['durationHours']+short['durationHours'])*30,'original_gate_counts':res,'fap':None},sort_keys=True,indent=2))
