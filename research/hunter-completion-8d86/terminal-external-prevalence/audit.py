"""Private reference metadata input, aggregate-only output. Design conditions, not calibration."""
import csv,hashlib,io,json,math,sys,zipfile
from pathlib import Path
from scipy.stats import beta,binom
base=Path(sys.argv[1]);plan=Path(__file__).with_name('PLAN.json')
H=lambda b:hashlib.sha256(b).hexdigest()
assert H(plan.read_bytes())=='b932ded6fb6d53a5014206fcd4c3c6b0059bf554e0f977888f3d6ab7bbc1fe72'
assert H(base.read_bytes())=='8183178fc96b6c1f6eebec8dd305ef5c37f494b687845663757f67d3f55b3653'
with zipfile.ZipFile(base) as z:
 manifest=z.read('SHA256SUMS.txt').decode().splitlines(); paths=[]
 for line in manifest:
  sha,path=line.split('  ',1);path=path.removeprefix('./');assert H(z.read(path))==sha;paths.append(path)
 assert len(paths)==len(set(paths))==43
 rows=list(csv.DictReader(io.StringIO(z.read('REFERENCE-TIC-AND-EXTERNAL-TPS.tsv').decode()),delimiter='\t'))
 assert len(rows)==len(set(r['tic'] for r in rows))==10000
 assert all(r['null']=='NOT_CERTIFIED' and r['tps_sensitivity']=='UNVERIFIED' and r['tps_exact_current_Product_SHA_match']=='UNVERIFIED' for r in rows)
 n=len(rows); incomplete=sum(r['hunter_scoped_status']!='BOTH_NATIVE_AND_SCOPED_PAIR_COMPLETE' for r in rows)
 groups={}
 for k in ('tps_historical_both_selected_no_TCE_releases','tps_effective_exact_pair_no_TCE_releases','tps_nominal_exact_pair_no_TCE_releases'):
  # Exclude conflicts from the negative evidence even when a different release records a non-detection.
  groups[k]={'reported_non_detection':sum(bool(r[k]) for r in rows),'overlap_with_any_historical_TCE':sum(bool(r[k]) and bool(r['tps_observed_TCE_releases']) for r in rows),'overlap_with_incomplete_Hunter':sum(bool(r[k]) and r['hunter_scoped_status']!='BOTH_NATIVE_AND_SCOPED_PAIR_COMPLETE' for r in rows)}
  groups[k]['hypothetical_negative_without_historical_TCE_conflict']=groups[k]['reported_non_detection']-groups[k]['overlap_with_any_historical_TCE']
 groups['exact_current_SHA']={'reported_non_detection':0,'overlap_with_any_historical_TCE':0,'overlap_with_incomplete_Hunter':0,'hypothetical_negative_without_historical_TCE_conflict':0}
 tce=sum(bool(r['tps_observed_TCE_releases']) for r in rows)
 assert incomplete==22 and tce==7
alpha=.025/3;limit=.01
def upper(n,k):
 return float(beta.ppf(1-alpha,k+1,n-k)) if k<n else 1.
def condition(n,kH,kE):
 uh=upper(n,kH);ue=upper(n,kE);f=uh/limit
 # q <= U_H/f0; f0 >= 1 - U_E/s_L.
 # To reach q <= limit need s_L >= U_E/(1-f). No feasible s_L if denominator <=0 or result >1.
 needed=ue/(1-f) if f<1 else None
 return {'n_hypothetical_iid':n,'worst_case_hunter_events_hypothetical':kH,'worst_case_external_events_hypothetical':kE,'hunter_upper':uh,'external_upper':ue,'required_null_fraction':f,'max_null_fraction_if_external_certain_detection':1-ue,'required_external_sensitivity_lower':needed,'mathematically_feasible_at_external_sensitivity_1':bool(needed is not None and needed<=1),'inversion_residual_hunter':abs(float(binom.cdf(kH,n,uh))-alpha) if kH<n else None,'inversion_residual_external':abs(float(binom.cdf(kE,n,ue))-alpha) if kE<n else None}
out=[]
for k,v in groups.items():
 m=v['hypothetical_negative_without_historical_TCE_conflict']
 out.append({'scope':k,**v,**condition(n,incomplete,n-m)})
prospective=[{'scope':'GEOMETRIC_MAX_OBSERVED_HYPOTHETICAL_ZERO_BOTH',**condition(233,0,0)},{'scope':'GEOMETRIC_MAX_FULL_ARCHIVE_HYPOTHETICAL_ZERO_BOTH',**condition(880,0,0)}]
# Explicitly optimistic assumption to show required sensitivity if external labels were fully observed.
prospective.append({'scope':'ALL_10000_LABELS_OBSERVED_OPTIMISTIC_NOT_TRUE',**condition(n,incomplete,tce)})
for row in out+prospective:
 for k in ('inversion_residual_hunter','inversion_residual_external'):
  assert row[k] is None or row[k]<1e-10
print(json.dumps({'scope':'DESIGN_ONLY_NO_FAP','plan_sha256':H(plan.read_bytes()),'source_archive_sha256':H(base.read_bytes()),'verified_manifest_entries':len(paths),'targets':n,'historical_TCE_conflicts':tce,'incomplete_replay':incomplete,'alpha_each':alpha,'joint_confidence_at_least':.975,'groups':out,'prospective_designs':prospective,'certified_independent_nulls':0,'external_sensitivity_lower_demonstrated':False,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,indent=2,allow_nan=False))
