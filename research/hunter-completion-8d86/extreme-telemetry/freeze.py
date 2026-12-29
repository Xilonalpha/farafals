"""Freeze physical diagnostics for all already defined extrema, no new selection."""
import hashlib,json
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
r=(here.parent/'empirical-block-generator/RESULT.json').read_bytes();assert H(r)=='f65075ce1cfaae0fbca0f40e301d8c26cf3cf5a9b750d2b5ae59b5b8502c16db'
p=(here.parent/'empirical-block-generator/PLAN.json').read_bytes();assert H(p)=='f0b9fda4efebb53b017f27d257c2f278cc1666b77c98e13115e06c8ceb7d6924'
previous=json.loads(p)
plan=dict(scope='TELEMETRY_AND_RAW_FLUX_DIAGNOSTIC_ON_ALL_PREVIOUSLY_DEFINED_WINDOW_EXTREMA_NOT_CALIBRATION',inputs=previous['inputs'],previous_plan_sha256=H(p),previous_result_sha256=H(r),
durations_cadences=previous['durations_cadences'],gap_max_cadences=previous['gap_max_cadences'],cadence_seconds=previous['cadence_seconds'],
columns=['TIME','TIMECORR','CADENCENO','SAP_FLUX','SAP_FLUX_ERR','SAP_BKG','SAP_BKG_ERR','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY','MOM_CENTR1','MOM_CENTR1_ERR','MOM_CENTR2','MOM_CENTR2_ERR','POS_CORR1','POS_CORR2'],
hypothesis='Heldout extreme not represented by resampled early orbit may coincide with background, pointing, centroid or a gap edge. Source columns are observations, not proof of cause. Retain all 16 extrema (2 sectors × 4 durations × 2 signs), no new threshold or detrending.',
method='Pin original FITS and verify every selected column using independent CFITSIO versus binary table parser, verify identical accepted native timestamp, PDCSAP flux/error with previous manifest. Reconstruct prior standardized window extrema exactly, record signed SAP/PDC local changes (ppm), background and position medians/ranges, distance to accepted and original raw row discontinuities and nearest nonzero QUALITY, training-window empirical feature ranges and descriptive ranks. When equal-duration preceding/following windows coexist in contiguous segment, compare event with adjacent flanks; no replacement for unavailable fields or flanks. Do not fit B, adjust any threshold or classify source based on association.',
references=['https://arxiv.org/abs/2301.01900','https://spacetelescope.github.io/mast_notebooks/notebooks/TESS/beginner_tour_lc_tp/beginner_tour_lc_tp.html','https://heasarc.gsfc.nasa.gov/docs/tess/LightCurveFile-Object-Tutorial.html'],calibrationEligible=False,protectedAccess=False,fap=None)
q=here/'PLAN.json';assert not q.exists();q.write_text(json.dumps(plan,sort_keys=True,indent=2,allow_nan=False)+'\n');print(H(q.read_bytes()))
