#!/usr/bin/env python3
"""Public aggregate of actual conditional rank evidence, no rank promotion or calibration."""
from pathlib import Path
import hashlib,json
D=Path(__file__).resolve().parent
raw=(D/'FIXED_B_RANK_RESULT.json').read_bytes();assert hashlib.sha256(raw).hexdigest()=='191f61a53c8053fa9fcfb28aae1f80a36d211b4f70f69108d5515086b4bd4606'
r=json.loads(raw);a={i:j for i,j in r.items()if i!='rows'};rows=r['rows'];a['fixed_rank_count']=len(rows);a['phase_fit_count']=303*5;a['cycle_partitions']=sum(m['cycle_partitions'] or 0 for x in rows for m in x['models']);a['per_host_model_consistency']=[]
for tic in [15363900,259377017]:
 sub=[x for x in rows if x['tic']==tic];a['per_host_model_consistency'].append({'tic':tic,'ranks':len(sub),'all_three_primary_exceeds_all_control_depths':sum(all(m['primary_exceeds_every_control_depth'] for m in x['models'])for x in sub),'any_model_primary_exceeds_all_control_depths':sum(any(m['primary_exceeds_every_control_depth'] for m in x['models'])for x in sub),'all_three_positive_primary_Z':sum(all(m['z_by_phase'][0]>0 for m in x['models'])for x in sub),'cycle_partitions':sum(m['cycle_partitions'] or 0 for x in sub for m in x['models'])})
print(json.dumps(a,sort_keys=True,indent=2,allow_nan=False))
