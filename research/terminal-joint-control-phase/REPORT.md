# Observed A/B shifted-control co-movement, before and after primary conditioning

Previous fixed common-depth pooling showed that no strict improvement over a single section is guaranteed with unknown cross-sectional covariance. We now test the specific question of whether the observed paired same-clock control-score patterns are explained entirely by a primary transit leaking into the baseline. This is a fixed-data scientific diagnostic, not a null experiment: the nominal clocks were chosen in A, the routes overlap and real transits or stellar variability can occupy control windows. No independence, false-alarm probability, or noise-covariance parameter is inferred from these correlations. See [Kepler DV](https://ntrs.nasa.gov/citations/20180001990) for the distinction between event statistics and the diagnostic bootstrap under a justified null law.

All 98 distinct previously frozen A geometries and their corresponding B products are used, for the three original phase controls (0.25, 0.5, 0.75) and three existing reference covariance models (white, OU400 ppm/.02d, OU1000 ppm/.08d). Both grouped input byte streams, original fit results and actual clock words are pinned in PLAN.json. The two directions have the exact same clock roster. No phase selection, new observation, period/epoch/duration reoptimization or catalogue lookup. Reuse the existing original Kotlin exposure trapezoid, grouped OU factor and original normal solver. For the first experiment fit constant, slope, and signed control depth; for the predeclared follow-up add the original A-sealed primary profile as a separate nuisance column, no masking or refitting its timing. The B depth and baseline are conditional fits, not a B ephemeris update. Independent Python innovations whitening, QR and scalar projection verify each finite fit and nested gain.

Inputs are 882 requested distinct geometry/model/phase pairs. Both experiments produce 879 finite A fits and 870 finite B fits (867 joint finite pairs, exactly the same pairs), preserving missing opportunities explicitly. Across all 3,498 finite conditional fits, largest Kotlin/Python absolute error <=1.381e-12 in signed z, <=3.815e-16 fractional depth. Both Kotlin replays and both independent Python outputs are byte-identical; the first Python summarizer required conversion of NumPy count types to built-in integers, preserved locally, no changes to calculations.

| Dataset / fixed model | Finite pairs | Observed same-phase r before | After profiling primary |
|---|---:|---:|---:|
| Public TIC 231717326 main / white | 39 | 0.96849 | 0.9567 |
| same / OU400 | 39 | 0.96029 | 0.9491 |
| same / OU1000 | 39 | 0.84332 | 0.8406 |
| residual / white | 41 | 0.10691 | 0.1018 |
| residual / OU400 | 41 | 0.06791 | 0.0565 |
| residual / OU1000 | 41 | -0.17017 | -0.1856 |
| Public TOI-270 / white | 209 | 0.74824 | 0.7425 |
| same / OU400 | 209 | 0.69371 | 0.6879 |
| same / OU1000 | 209 | 0.35770 | 0.3567 |

The complete within-geometry triple-centered correlation (subtract the mean of the three phase contrasts per geometry) also remains essentially unchanged in the main and TOI-270 groups, despite removal of primary contribution. The residual group can be weak or negative depending on the conditional covariance model. These are descriptive statistics; they are not an estimate of stochastic cross-sector noise covariance, because the same physical signals and overlapping selected routes contribute to the observed phase patterns.

Exact same-route comparison at descriptive signed levels (not engine thresholds):

| Joint control tail | Before | Primary profiled | Same pair retained |
|---|---:|---:|---:|
| A and B ≥ 3 | 27 | 27 | 27 |
| A and B ≥ 5 | 20 | 20 | 20 |
| A and B ≤ -3 | 51 | 19 | 18 |
| A and B ≤ -5 | 34 | 7 | 7 |

The strong positive controls persist at exactly the same phase pairs. Profiling the primary removes many coincident negative control tails (consistent with primary-related baseline leakage), but it does not explain away the paired positive controls or the observed same-phase correlation. This supports investigating astrophysical overlapping transits and instrument effects rather than assuming independent null evidence or relaxing B controls. It does not show that the coefficients correspond to false alarms, true planets, or a superior detection engine.

Reproduction: pin inputs by PLAN.json, compile RunPairedControl.kt and RunPairedControlJoint.kt with the preserved original Kotlin sources (HunterCorrelatedTransitDiagnostic.kt SHA c781336f584b8aaa27ba165369aac5899eb5fd3236d6c55f61104231c8ea7494, HunterJointTransitDiagnostic.kt SHA b2975213a75a6f436ae3b553081758b03cfae359be3083d954867b21dfbab6a2, ExactRawFitsCadence.kt SHA 6203d17c606d2038e7c487f6f56910553a7918bdcd17b6cb2b744aef9becd0d7). Run each jar on existing A and B input, then verify.py, verify_joint.py and compare.py. Aggregate JSONs retain the numerical results and exact output digests without duplicating photometry. No protected data, no production changes, no APK, no FAP/FPP/NFPP, no newly certified nulls.
