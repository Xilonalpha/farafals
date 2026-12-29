# Local robust sidebands and event-cluster overlap control

Research-only independent estimator at base 0434f19, not the stationary-OU pilot or a Hunter gate. [Hippke et al.](https://arxiv.org/abs/1906.00966) benchmark robust time-window detrending for transit preservation; [Pont et al.](https://doi.org/10.1111/j.1365-2966.2006.11012.x) show why correlated samples cannot be counted as independent cadences. Our pilot uses a weighted local linear trend with Tukey bisquare weights on sidebands, not their released implementation. It permits a separate time-local trend for each event rather than transferring a common fitted stationary covariance from A to B.

Four new targets relative to the prior TOI-4860 / TIC 46432937 OU experiment. Reuse the pre-existing discovery-only Kotlin BLS period/epoch/duration in the pinned orbit-refinement report. No holdout fitting of the ephemeris. Read the corresponding four later-sector PDCSAP native 120 s observations from public MAST independently with Astropy, verify SHA-256, TIC and sector, require QUALITY zero and finite positive flux/error. Inject a synthetic 75-ppm decrement before **this** baseline estimation only (not pixels or SPOC). The secondary is narrower and wholly inside alternating predicted primary windows (2× period); it is not identical to the primary template. Controls use both ±0.20 primary-period shifts. Baselines exclude the known primary and test template plus shoulders; they require at least five sideband measurements each side. Then solve the two exposure-integrated template depths jointly, never removing the coincident cadences. Under four usable event blocks or with a rank-deficient template matrix, the fit is incomplete. Individual event scores supply a sandwich variance estimate that allows arbitrary residual covariance within an event, but does not model dependence between events, ephemeris errors, or all baseline-estimation uncertainty. With four clusters the uncertainty in particular is descriptive only.

| Target | Later S | Embedded support; outside dominant transit | Usable blocks | Original fit ppm | Paired injected increment ppm | Cluster error ppm |
|---|---:|---|---:|---:|---:|---:|
| GJ 367 | 36 | 428; 0 | 69 | +27.54 | 74.98 | 29.66 |
| TOI-6255 | 56 | 399; 0 | 111 | −26.60 | 75.01 | 109.98 |
| LHS 3844 | 102 | 225; 0 | 46 | −85.84 | 74.64 | 282.81 |
| π Men | 28 | 117; 0 | 4 | −22.59 | 74.98 | 13.66 |

Shifted unmodified fitted decrements by +/− phase were −60.85/−12.20, +44.99/+32.89, −406.21/−383.75, and incomplete/−4.44 ppm, respectively. Their paired increments are zero to 0.001 ppm because the fixed shifted profiles and frozen sidebands are disjoint from the injection by design; this is a specificity/implementation control, not an empirical false-alarm rate. Twelve scenarios share four observational products, and the null status of all real windows is not adjudicated. TOI-6255's historical timing transfer failed and GJ 367's was partial; this engineered injection does not recover the actual primary or verify an ephemeris. None of the embedded decrements is a real detected secondary, and additive injection does not model intersecting planet silhouettes on a limb-darkened star.

    python3 -m pip install numpy astropy
    python3 repair_audit/planet_hunter/replay-local-block-overlap.py /tmp/local-block

The entry point runs a labeled synthetic known-truth check and an incomplete-support negative check, then authentic pinned-product trials. It verifies the local estimator and paired transfer at fixed timings only. The Android app, a blind survey, marginal sensitivity and FAP were not validated. No production changes.
