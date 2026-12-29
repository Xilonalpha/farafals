"""Freeze metadata-only physical regime overlap on four other public products."""
import hashlib,json
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
m=(here.parent/'mono-screen-lane/INPUTS.json').read_bytes();assert H(m)=='05612f06d8b19700dd7abcc5640b2d8da4fdbcb8f91f9f46ad0bba7cd4786c74'
old=json.loads(m);inputs=[q for q in old['inputs'] if q['tic'] in (231717326,259377017)]
assert len(inputs)==4 and {q['sector'] for q in inputs}=={97,98}
plan=dict(scope='METADATA_ONLY_CALIBRATION_REGIME_SCREEN_NOT_NULL_ELIGIBILITY',inputs=inputs,prior_inputs_sha256=H(m),durations_cadences=[15,30,60,120],cadence_seconds=120,gap_max_cadences=1.5,major_gap_days=.25,
columns=['TIME','TIMECORR','CADENCENO','QUALITY','POS_CORR1','POS_CORR2','MOM_CENTR1','MOM_CENTR2','SAP_BKG','PDCSAP_FLUX_ERR'],
hypothesis='Comparable observed pointing, centroid, background and measurement-error regimes may enable a justified conditional noise model; lack of empirical interpolation support is a reason to abstain. A necessary descriptive screen is not proof of covariate distribution overlap, weighted exchangeability, stationary noise, astronomical null or eligible independent controls.',
split='From admitted native timestamps in each already pinned public product, use spacecraft TIME-TIMECORR. Split at every gap >0.25 d; compare every consecutive pair of such segments and every segment chronological midpoint half, including insufficient blocks with explicit status. Never choose by flux or score. Contiguous windows require successive timestamps within 1.5 nominal cadences and exact window length. Same durations as previous pilot.',
features='For each window compute median of 6 physical columns (two position corrections, two measured centroid components, background, uncertainty). Three representations, without picking winner: absolute medians; subtract each segment/partition median of the four position/centroid columns only (metadata-only recentering diagnostic, not established physical invariance); four position/centroid within-window ranges with background/error medians unchanged. Compare test vectors to all-finite training empirical 6D axis-aligned rectangle plus pairwise 2D convex hulls for both position and centroid. Use numerical roundoff only in hull checks, independently compare half-space and oriented-edge implementation. Missing or degenerate support remains unavailable, no threshold relaxation.',
stop_rule='Report every comparison and representation. No new photometric generator or weights unless original astronomical/independence and same-family requirements are separately met. Do not select or use a preferred representation based on this diagnostic. Never treat overlapping windows as independent trials. No new target IDs or protected data.',
references=['https://arxiv.org/abs/1904.06019','https://arxiv.org/abs/1903.04684','https://iopscience.iop.org/article/10.3847/2515-5172/adef3a'],calibrationEligible=False,protectedAccess=False,fap=None)
q=here/'PLAN.json';assert not q.exists();q.write_text(json.dumps(plan,sort_keys=True,indent=2,allow_nan=False)+'\n');print(H(q.read_bytes()))
