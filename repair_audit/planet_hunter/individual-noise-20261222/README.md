# A-only noise covariance estimation
Production numerical source implements a scalar state-space exponential
covariance identical to celerite2 RealTerm (kernel a = sigma², c = 1/tau),
with reported independent measurement errors plus fitted white jitter.
Source: [celerite2 Python core](https://github.com/exoplanet-dev/celerite2/blob/658d567c10057b359023e4d43dbee8a2df568c3d/python/celerite2/core.py),
[RealTerm](https://github.com/exoplanet-dev/celerite2/blob/658d567c10057b359023e4d43dbee8a2df568c3d/python/celerite2/terms.py).
MIT license included for attribution. New Kotlin code derives scalar OU
innovations independently, extending the previous research-only profile
likelihood script. Upstream implementation warns that RealTerm alone may
behave poorly; no universal model is asserted.

A-only exclusion of exposure overlap with frozen primary transit. GLS profiles
intercept and slope after whitening. White-only jitter-only model fit first,
then amplitudes/decay/jitter finite grid and bounded coordinate refinement
(238 likelihood evaluations). Numerical domain depends only on A: sigma/jitter
0–4×max(A standard deviation,A median reported error), tau median gap/4 to
A span. A boundary flag reports constrained fits. This is not a continuous
global maximizer, posterior, hyperparameter uncertainty estimate, or statistical
promotion test. B is scored with the same A covariance parameters and primary
mask; only B's nuisance intercept/slope is profiled, never the ephemeris or
covariance. Unknown secondary signals or nonstationary systematics can bias
these estimates. No local FAP.

Nine synthetic (explicitly synthetic) irregular heteroscedastic profile
likelihoods matched celerite2 0.3.2 (max discrepancy 1.37e-12).
Eight likelihood evaluations on four SHA-pinned archived TESS FITS products
for HAT-P-2 b (TIC39903405) and a known eclipsing binary TIC178284729 matched
within 8.3e-10. Production Kotlin DETREND and FITS numerical source extraction
was used, no new detection claims; preexisting A-blind ephemerides preserved.
The comparison uses identical rows and covariance parameters in the original
Python library. Fitted OU vs individually optimized white jitter:
HAT-P-2 A delta log likelihood +720.010; B +1643.411.
Binary A +1004.325; B +1250.138.
Positive likelihood improvement is not planetary evidence; both improve.
These two objects are prior observations, not a new independent population.
