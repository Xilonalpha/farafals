# Individual-covariance, physical-shape and sector-stack review (22 December 2026)

Base 671a774. Scope: fixed A ephemerides; no new candidate promotion, catalog edit, FAP or statistical threshold. Real comparative cohort is the prior 18 distinct TIC (10 planets, eight eclipsing binaries), plus 12 additional TIC (six planets, six binaries) selected before the new FITS replay. The SHA-ranked selection is independent of observed flux and excludes prior pinned cohorts listed in freeze-roster.py. The eligible weak-transit stratum was empty after exclusion in sectors 1–26: no replacement from the remaining strata was counted as a weak transit. 60 paired FITS plus six later-sector products downloaded from official STScI, with SHA-256; one additional TPF. Each blind engine search uses only original A or alternate A flux. The B duration is used to set the existing search interval, not flux. All comparisons retain the existing numerical and catalog vetoes. Matching is a pinned post-search comparison within 1% of the published period, not planet confirmation.

## Exact failure gate in the preceding 10-planet sample
|Target|Relevant original-trend blind result|First reason no all-numeric acceptance|
|---|---|---|
|TOI-1798.02|0.437525d, SDE 8.605, A count 2|3-event gate; B 1/52, one control|
|TOI-6000 b|0.473341d, SDE 4.717|wrong peak for 0.448959d, low SDE|
|TOI-6662 b|0.293967d, SDE 14.082|B 0/85; separate 2P alias has measured secondary A 6.105 and B 7.562 heuristic SNR|
|TOI-1807 b|0.549248d, SDE 9.417|B 5/31 and 3 controls|
|Kepler-1084 b|1.056790d instead of 2.053337d, SDE 4.766|weak 66.3ppm planet not recovered; unrelated/alias peak|
|Kepler-408 b|9.802945d instead of 2.46502d, SDE 4.657|weak 30.6ppm planet not recovered|
|TOI-1136 c|12.523577d instead of 6.2574d, SDE 4.415|2P alias, low SDE, morphology|
|HAT-P-7 b|2.204496d, B 8/8, zero controls|B secondary SNR 3.610923, not odd/even (0.619979); real hot-Jupiter occultation is known, see below|
|TOI-771 b|2.326230d, A SDE 9.907|B 3/8, zero controls|
|HAT-P-2 b|5.637213d|all numerical controls passed|

The exact failed gate is measured; causes of lost B events and misranked A peaks are not established by this table alone. SDE and morphology significance are existing uncalibrated screening quantities. HAT-P-7 occultation is physically expected: Borucki et al. (2009), DOI 10.1126/science.1178312, reported optical occultation 130±11 ppm (Kepler); Wong et al. (2021), DOI 10.3847/1538-3881/ac0c7d, report 127(+33/−32) ppm with TESS sectors 14/15. Our fixed-A conditional B fits produce secondary contrasts in the same order of magnitude; no retrospective phase adjustment or veto relaxation. This supports investigating astrophysical interpretation, not classifying all secondary signals as planetary.

## Comparative discovery and discriminators
|Cohort|Trend used for blind A|Planet correct period|Planet A qualified|Planet all numerical filters|EB all numerical filters|
|---|---|---:|---:|---:|---:|
|Prior 10 planets / 8 EB|original|6/10|5/10|1/10|1/8|
|Prior|alternate|6/10|5/10|0/10|1/8|
|New 6 planets / 6 EB|original|4/6|2/6|1/6|0/6|
|New|alternate|5/6|2/6|1/6|0/6|

Both trends are evaluated by the same original trend A/B morphology/repeat rules. The new extra period is TOI-2260 b but insufficient evidence to promote. Both recover TOI-824 b at 1.393329d with full numerical controls. The alternative blind search is not promoted into the operational search: there is no increase in validated yield. Baseline here means original detrending and **current** 671a774 rules, not the historical motor before removal of the 30,000-ppm gate.

Detached EB TIC178284729 passes the present original/alternate full numeric screening because its primary ephemeris reproduces 10/10 B events, no controls, and both legacy morphology heuristics pass. Real TPF localization is NEAR_TARGET (0.890361 pixels); true on-target EB cannot be excluded by centroid alone. The previous fixed-noise alternative-trend parity contrast was ~7515±1044 ppm, but when modeling original-trend data with individually estimated covariance the conditional parity contrast is only ~96±1713 ppm (uniform geometry), so this is not a robust general veto. Do not remove the known EB catalog veto. TRICERATOPS-inspired aperture Gaussian geometry is explicitly conditional, not a fully calibrated PRF; neighbor-specific contamination cannot be computed without verified comparable TESS-band magnitudes, pixel positions and epoch. See aperture report.

## Integrated models and independent numerical verification
* celerite2 RealTerm-equivalent exponential covariance with fitted jitter. Estimate only from A outside A-frozen primary exposure windows, finite grid + bounded profile likelihood, exact OU innovations; GLS profiles baseline/slope. No optimization on B. 17 likelihood comparisons to original celerite2 (9 synthetic+8 real) match ≤8.3e−10. In 37 qualified original A hypotheses (20 previous, 17 new), B log-likelihood relative to A-trained white jitter improves 33, ties two, worsens two. The hypotheses reuse observations and include EBs: not independent null trials. No FAP or proof of a universal covariance law.
* Quadratic limb-darkening transit integral, contact geometry and impact; 8,712 numerical flux checks across 72 geometry/exposure combinations compare with batman 2.5.3 (max 0.00850 ppm) and PyTransit 2.14.0 (max 0.23868 ppm). GPL reference implementations only used externally; no copied code. Fit scales and conditional covariance errors, not measured radius or impact. Shape assumptions explicitly declared; not posterior intervals.
* Across distinct selected B sectors, estimate fixed-A primary depths separately; weighted mean plus conditional SD upper bound from Cauchy–Schwarz even with unknown between-sector correlation. Conditional covariance assumed; not a confidence interval of true FAP. B stack must preserve sector identities and existing controls. The real third-sector sample demonstrates a serious counterexample: EB TIC284461108 at 0.349479d has 53/53 and 56/56 B/C supports, zero off-phase controls, stacked conditional depth 2003.38±77.24 ppm under the uniform model. Secondary morphology rejects it (A 23.724, B 19.503 uncalibrated SNR); stacking alone is not planet discrimination.
* Original DAVE reference was already executed on 40 products in the previous lot. The phase scan remains A-only, no copied proprietary DAVE pipeline files, no inherited FPP. TRICERATOPS original MIT implementation/license reviewed; no scenario probabilities borrowed.

All new diagnostics are wired in HunterSurveyRunner for native first-pass candidates, including failed cross-trend reviews; all acceptance decisions remain intact. Missing covariance/identity/geometry is explicitly unavailable. Tests and reproduction scripts are retained. Catalog/main unchanged. The 21-limitations register retains scoped corrections and open/partial classifications; this lot improves scientific diagnostics and false-positive understanding, not the validated blind detection rate. The user controls Exoplanet Archive separately.

Sources: [celerite2 API](https://celerite2.readthedocs.io/en/latest/api/python/), [batman docs](https://lkreidberg.github.io/batman/docs/html/tutorial.html), [PyTransit](https://github.com/hpparvi/PyTransit), [DAVE](https://github.com/exoplanetvetting/DAVE), [TRICERATOPS](https://github.com/stevengiacalone/triceratops), [TESS EB archive](https://archive.stsci.edu/hlsp/tess-ebs), [NASA Exoplanet Archive TAP](https://exoplanetarchive.ipac.caltech.edu/docs/TAP/usingTAP.html), [Kepler DV](https://doi.org/10.1088/1538-3873/aab694).

Independent FITS inventory: 66 files, 1,245,694 rows, 1,030,239 finite QUALITY=0 positive-error cadences (Astropy header/data inventory, not a proof all 66 contributed to all fits). 60 paired FITS and six preselected later sectors. The existing original A qualifying hypotheses create the third-sector measurements; not all third-sector products have an eligible hypothesis.

The 72 new-cohort grid rows and 51 conditional fit rows were replayed with the Gradle-compiled production classes (not just extraction) and both TSVs were byte-identical.

The two pre-existing LHS3844 / grazing EB controls were rerun as additional regression (four FITS, 12 blind grids), separate from the 66-file cohort inventory.

Full JVM test suite: 731/731 on 190 suites, 0 failures/errors/skips; initial read-only Robolectric cache obstruction corrected by exact verified offline runtime. Existing Android instrumented tests compiled; no actual device execution. Debug APK assembled and byte-identical across retry.
