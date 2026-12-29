"""Freeze empirical block-generator model-criticism pilot, no target selection."""
import hashlib,json
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
raw=(here.parent/'mono-screen-lane/INPUTS.json').read_bytes();assert H(raw)=='05612f06d8b19700dd7abcc5640b2d8da4fdbcb8f91f9f46ad0bba7cd4786c74'
obs=json.loads(raw);old=(here.parent/'OU_NULL_TRAINING.json').read_bytes();prior=json.loads(old)
inputs=[]
for sec in (10,11):
 x=next(x for x in obs['inputs'] if x['tic']==15363900 and x['sector']==sec);q=next(q for q in prior['fits'] if q['sector']==sec)
 assert x['digest']==q['sha256'] if 'sha256' in q else x['digest']==q['sha']
 inputs.append(dict(tic=15363900,sector=sec,filename=x['filename'],input_sha256=x['input_sha256'],fits_sha256=x['digest'],train_rows=q['train_rows'],holdout_rows=q['holdout_rows'],train_median=q['training_median'],train_end=q['train_end'],holdout_start=q['holdout_start']))
plan=dict(scope='EMPIRICAL_GAP_AWARE_BLOCK_GENERATOR_HELDOUT_TAIL_MODEL_CRITICISM_NOT_NULL_CALIBRATION',inputs=inputs,source_manifest_sha256=H(raw),previous_training_sha256=H(old),
hypothesis='Nonparametric empirical standardized-flux block resampling may preserve extreme negative/positive transit-duration window sums better than iid marginal draws. Do not fit B or claim that actual data are null.',
split='Existing first spacecraft orbit only training, second heldout; original accepted PDCSAP native rows. Fixed training median from existing A-only fit. No detrending, no signal removal, no new selection. First gap >0.25 d; lengths and boundaries previously pinned.',
models=[1,360,720],durations_cadences=[15,30,60,120],cadence_seconds=120,gap_max_cadences=1.5,draws=199,seed=20261229,
generator='For length 1 sample standardized training residuals iid; for 360/720 select uniform source start and geometric requested length. Continue only up to contiguous source and destination segment ends; restart with fresh draw. No wraps across gaps. These modifications are not exactly the stationary bootstrap and cannot establish stationarity. Holdout times/errors fixed, no heldout flux opened until generated maxima frozen. Each standardized draw maps to the fixed holdout measurement-error grid.',
statistic='At every contiguous observed window of 15/30/60/120 native cadences, calculate signed sum of standardized fractional flux divided by sqrt(n). Take maxima of negative and positive sign separately, and joint maximal absolute magnitude; no new operational statistic or FAP. Report counts and rank of observed joint directional max relative to 199 artificial draws, not p values.',
criterion='Preflight rejection only: an observed directional joint max strictly above all but four of 199 artificial values is outside the nominal 97.5% one-sided predictive tail (inclusive upper count <=4; 1+count <=5 of 200). Assess both directions and both sectors descriptively, not multiple-test adjusted or independent. Do not select block length on holdout. Even if no exceedance, stationarity and astronomical null law remain unproven; no production promotion, no full BLS resampling yet.',
budget='3 fixed models × 2 sectors × 199 draws = 1194 finite draws, at most 8,000 native cadences each and four duration prefix sums; no expensive orbital-grid rerun. Single exploratory gate; no repeat with tuned lengths on these data.',
references=['https://doi.org/10.1080/01621459.1994.10476870','https://proceedings.mlr.press/v75/chernozhukov18a.html'],calibrationEligible=False,protectedAccess=False,fap=None)
q=here/'PLAN.json';assert not q.exists();q.write_text(json.dumps(plan,sort_keys=True,indent=2,allow_nan=False)+'\n');print(H(q.read_bytes()))
