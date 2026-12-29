#!/usr/bin/env python3
"""Read only archived exact DEB summary; do not generate or infer probabilities."""
import hashlib,json,sys
from pathlib import Path
b=Path(sys.argv[1]).read_bytes()
assert hashlib.sha256(b).hexdigest()=='5d97320f0bb838159c10bd2d1d9791693722151a1f11858415c8e7847c580420'
assert hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()=='b5e3651f6ed26a48536133a84e1f0eab670abbb4'
s=json.loads(b);assert s['artifact_receipts']==s['expected_pairs']==12
m=s['method_results'];assert set(m)=={'adaptive_defensive_is','smc','dynesty'} and all(x['four_seed_and_paired_range_checks_pass'] is False for x in m.values())
assert s['calibrated_fap'] is None and s['calibrated_fpp'] is None and s['calibrated_nfpp'] is None
completed=[x for x in s['cross_method_evidence_agreement'] if x['all_four_replicates_both_complete']]
assert len(completed)==1 and completed[0]['difference_log_mean_evidence']==-31.921049984758724
print(json.dumps({'source_sha256':hashlib.sha256(b).hexdigest(),'existing_method_count':len(m),'methods_passing_frozen_convergence':0,'complete_paired_cross_method_comparisons':len(completed),'existing_difference_log_mean_evidence':completed[0]['difference_log_mean_evidence'],'certified_DEB_mass_interval':None,'conditional_roster_enclosure_status':'UNAVAILABLE_MISSING_CERTIFIED_SCENARIO_MASS','calibrated_fap':None,'calibrated_fpp':None,'calibrated_nfpp':None,'not_new_simulation':True},sort_keys=True,indent=2))
