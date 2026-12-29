# Independent conditional difference-image shape comparison (S97)

A separately specified bounded comparison uses the original publicly
archived SPOC sector-97 difference-image pixel summary for TIC 231717326,
TCE 1 (15 transits), and the four previously conserved official PRF model
nodes. The two nominal positions, flux/error values, exact event identity,
and model inputs are unchanged. No new photometry or protected data was
accessed. The method is a fixed-source profile of weighted pixel residuals,
following the physical premise of PRF fitting in [Twicken et al. 2018,
section 3.4.2](https://arxiv.org/abs/1803.04526) and the official
[TESS DV product definition](https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/active-missions/tess/_documents/EXP-TESS-ARC-ICD-TM-0014-Rev-F.pdf).
It is not a reproduction of the complete SPOC centroid estimator.

All 121 valid signed difference-image pixels were kept; each template
covers every pixel. The fixed nominal positions are rounded to the model
stamp center, with all 81 interleaved phase planes profiled equally for
each source, without assuming the mapping from phase ordinal to the
true subpixel coordinate. Field interpolation reuses the earlier exact
source functions and verified model nodes. For fixed template t, diagonal
weights w=1/sigma^2 and image y, the nonnegative amplitude is
max(0, sum(w*t*y)/sum(w*t^2)). With a free constant, use weighted centered
vectors and recover the intercept. Every scalar fit agrees with independent
weighted least squares (including the nonnegative boundary treatment).
No pixel covariance is available. The statistic is conditional diagonal
weighted residual sum of squares; no chi-square or likelihood-ratio
reference distribution is asserted.

| RAWX convention | Constant fitted | Target minimum | Neighbor minimum | Neighbor − target | Leave-one-pixel delta range |
|---|---|---:|---:|---:|---:|
| RAWX | no |213.464|14460.208|14246.743|10729.603–14248.372|
| RAWX | yes |195.276|14433.870|14238.594|10735.346–14241.510|
| RAWX+44 | no |224.076|14495.687|14271.611|10756.386–14273.220|
| RAWX+44 | yes |206.009|14468.920|14262.911|10761.673–14265.863|

For each of four variants, all 121 leave-one-pixel omissions still favor
the target among these two conditional templates (484/484 comparisons,
not independent observations). This adds evidence that the measured spatial
shape is much better matched by the target than this specific Gaia/TIC
neighbor, rather than relying solely on centroid displacement or aperture
flux. It agrees with the official event-specific SPOC centroid. The tested
neighbor is still photometrically capable of a deep eclipse, as shown by
the previous finite-stamp capture calculation. Neither actual astrometric
covariance, full model uncertainty, time-dependent pointing, all possible
contaminants nor out-of-stamp flux is certified. The target residual also
exceeds the nominal degrees of freedom under either simple template.
No neighbor is declared excluded and no FAP/FPP/NFPP is inferred. This
one known public event is not a validation sample or independent null.

PLAN.json specifies the complete bounded comparison; script reproduces
all phase profiles. SUMMARY.json.gz retains per-omission minima, fitted
amplitudes and intercepts, and full-result SHA-256. Two separate executions
produce byte-identical full results; the full raw profiles are reproducible
from the original model and XML bytes already conserved, so they are not
duplicated in the repository. No production or thresholds changed.
