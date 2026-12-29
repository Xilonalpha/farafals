# Frozen 2a3dc7a — false-positive discriminators and uncertainty challenge

This is a finite targeted regression, not a population-wide validation. Source
checkout: `2a3dc7a6d132ed5172e9e1d45d9687f542f160bd`. Existing optical
nominees were produced by blind A search; no published ephemeris entered the
new pixel evaluation. The twelve target-pixel products were specified in
`frozen-tpf.tsv` before inspecting the new TPF flux. The selected stars
deliberately challenge previously known failure modes, so this panel is not
a fresh representative negative validation set. No source modification,
new statistical cutoff, promotion, catalog change or FAP was made.

## Original methods and exact implementation boundary

Original DAVE repository inspected at
[aea19a30d987b214fb4c0cf01aa733f127c411b9](https://github.com/exoplanetvetting/DAVE/tree/aea19a30d987b214fb4c0cf01aa733f127c411b9):
MIT license, separate model-shift and PRF/difference-image code
(`diffimg/tesscentroid.py`, `diffimg/tessprf.py`), not equivalent to a
single positive-pixel centroid. Original TRICERATOPS
[d20875c27d6761349cf032728bb4a59ec732a84d](https://github.com/stevengiacalone/triceratops/tree/d20875c27d6761349cf032728bb4a59ec732a84d):
MIT, `triceratops/triceratops.py` `calc_depths` uses aperture-integrated
Gaussian flux contribution with TESS-band magnitudes; `calc_probs` compares
specific astrophysical scenarios, including blends, with population priors.
The current upstream distinguishes dilution-corrected PDCSAP from raw SAP.
This is not a detection FAP. No external Bayesian FPP/NFPP computed here.

[NASA Kepler DR25 Robovetter minor flags](https://exoplanetarchive.ipac.caltech.edu/docs/koi_comment_flags.html)
and [Kepler data product descriptions](https://exoplanetarchive.ipac.caltech.edu/docs/PurposeOfKOITable.html)
separate not-transit-like, stellar eclipse, centroid offset and contamination
by ephemeris match. Kepler thresholds cannot be transplanted automatically
to the TESS population, search statistic and local implementation.

Production `TessPixelAudit.read` in the frozen commit processes original
SPOC PIXELS/APERTURE extensions, checks mission FITS checksums, target and
sector identities, uses quality-zero rows, aligns pre/post baseline means
temporally, computes descriptive positive-pixel centroid and a disjoint
control. The target capture fraction is conditional, not actual dilution.
Its localization uncertainty field is not estimated; the final centroid
uses a pixel selection on the same images. No PRF fit or full WCS uncertainty.
`HunterAutonomousVetting.review` explicitly calls the actual pixel engine
for selected products, but reports REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED.
External field audit is positional only, Gaia reference epoch not propagated,
G-band 42 arcsec geometric crowding proxy, no full TESS PRF. A missing
source response cannot be interpreted as no contamination.

## Executed independent pixel-data replay

Exact unmodified `TessPixelAudit.kt` and `TessApertureContamination.kt`
from frozen source compiled with exact checksum and clock primitive source
excerpts from `TessFitsLightCurveEngine.kt`; standalone Kotlin 2.0.20 JVM
entry point invokes the real `TessPixelAudit.read` used by the app. All
12 official public MAST TPF downloaded, 557,550,720 bytes, 227,567 rows,
203,946 accepted rows and 188 signal/191 control windows. Kotlin computation
and transport SHA-256 agree for every product. Not an Android runtime/device
or full end-to-end catalog/notification execution.

| TIC / identity | A/B signal windows | A/B control windows | A/B offset pixels | A/B result |
|---|---:|---:|---:|---|
| 424865156 HAT-P-7 b | 12 / 8 | 11 / 9 | 0.102 / 0.274 | near / near |
| 229510866 TOI-1181 b | 11 / 11 | 12 / 11 | 0.167 / 0.328 | near / near |
| 178284729 known EB | 9 / 10 | 10 / 10 | 0.890 / 0.356 | near / near |
| 362259855 secondary-veto EB | 28 / 27 | 29 / 27 | 2.658 / 2.816 | control alert / control alert |
| 229751802 harmonic-veto EB | 33 / 31 | 34 / 31 | 0.236 / 0.286 | near / near |
| 233120979 known EB | 5 / 3 | 4 / 3 | 0.148 / 0.205 | near / control alert |

9/12 products near-target and 3/12 control alerts. All 12 position
uncertainties remain null. 178284729 is still the decisive counterexample:
fixed-B 10/10, zero photometric controls, baseline morphology and third-alias
pass as documented previously; now **both** TPF sectors near-target.
Previous independent Gaia DR4 epoch RV at the same photometric period
found no coherent RV modulation (33 valid rows, constant chi-square 62.2669,
fixed circular phase 62.2270), not confirmation or proof of a planet.
The actual EB catalog safeguard remains essential. For 233120979 the
held-out pixel control offset is 0.374 px (3 signal/3 control windows), new
evidence for caution but not a generally calibrated discriminator. The
362259855 control is at half-phase, consistent with the previously strong
secondary; the offsets for signal/control both exceed 2.6 pixels, which
warrants localization follow-up but is not a source identification without
a proper PRF, propagated astrometry, source-specific flux or independent
position uncertainty. Third-phase aliases and pixel checks are complementary.

Both hot-planet controls stay near target despite B secondary warnings
(HAT-P-7 216.877 ±60.061 ppm; TOI-1181 138.824 ±41.436 ppm, conditional
existing heuristic errors). The published HAT-P-7 optical occultation is
real. Previous conditional physical albedo excursions for HAT-P-7
0.339–0.876 and TOI-1181 0.189–0.507 do not represent confidence intervals;
the similar eclipse scenario for EB362259855 has conditional albedo 0.932
but secondary/primary ≈31%. No relaxation of existing vetoes.

## Uncertainty gap quantified

Current receipt records explicitly
`parameterUncertaintyStatus=NOT_ESTIMATED` and
`holdoutEphemerisCovarianceStatus=NOT_ESTIMATED`. The logged
`holdoutEpochAnchoredGridHalfStepDriftMinutes` is a discretization bound,
not a confidence interval in period or epoch. A-selected noise hyperparameters
and the three fixed physical shapes report only conditional depth-fit errors;
they cannot describe marginalized parameters or an unbiased post-selection
posterior. Recomputed `geometry-sensitivity.tsv` directly from prior
actual-Kotlin standard-original receipts:

- EB178284729 B-depth alternatives 85,984–137,113 ppm;
  conditional errors 841–1,386 ppm; span / max error 36.89.
- EB229751802 B-depth alternatives 13,438–36,279 ppm;
  conditional errors 421–780 ppm; span / max error 29.28.
- EB233120979 B-depth alternatives 7,620–9,429 ppm;
  conditional errors 165–212 ppm; span / max error 8.55.

These are deliberately conditional shapes, not physical geometry fits or
uncertainty estimates for an EB. The dependence exceeds nominal statistical
errors, demonstrating why quoted conditional errors cannot be repurposed as
meaningful marginal precision. The previous A-only conditional geometry
pilot also found b<0.95 and positive fixed-B contrast for both investigated
EBs; fitted shape alone cannot discriminate. A genuine period/epoch
covariance from A-only individual event timing, geometry/stellar parameter
uncertainty, noise-law uncertainty, injection/recovery and independent
validation are still required; B cannot be reused for refinement and then
claimed as independent validation. No FAP/FPP or measured physical
parameter uncertainty provided here.

## Quantitative acceptance boundary and missing classes

Prior separate panels: exact distinct-EB numerical passes 1/8 cross-trend,
0/8 secondary physics, 0/6 development after third alias, 1/6 fourth
holdout, 2/6 fresh Astropy comparison with current Kotlin, and 1/6 with
unpromoted full grid. Illustrative one-sided exact 95% upper bounds
assuming independent Bernoulli units are 47.07%, 31.23%, 39.30%, 58.18%,
72.87%, 58.18% respectively. Do not pool development and holdout or compare
different procedures as one trial. These are numerical false passes, **not**
actual catalog-aware false promotion estimates. With zero false promotions
among representative independent negatives, at least 59 independent units
are needed for the proposed project requirement of a 95% upper bound ≤5%.
That requirement is not NASA or a universal scientific criterion and is
distinct from local FAP. No complete end-to-end false-promotion denominator
was measured here. No new promotion.

No independent representative variable-only, instrument-artifact-only or
ground-truth off-target blend cohort was adjudicated and run end-to-end in
this challenge. The EB offset/control examples are not enough to label
those populations. A calibrated actual PRF field simulation, complete
epoch-correct TESS-band neighbor roster, source-linked ephemeris, reliable
covariance, and independent follow-up are missing. A valid future study
requires these distinct negative strata, predeclared decisions, blind
catalog-label-independent search, and exact pipeline accounting of
unavailable/inconclusive results.

## Reproduction
`freeze.py` constructs the pre-existing A-only candidate schedule from
frozen repo evidence; `frozen-tpf.sha256` authenticates the schedule.
`fetch-tpf.py` downloads official MAST products; compare new hashes
against the existing `tpf-receipts.tsv`. `reproduce.sh` compiles direct
production pixel sources and exact shared primitive excerpts, replays all
12 products. `rates.py` and `geometry-spread.py` produce the two
derived descriptive TSVs. No FITS binary is bundled.

## Exact source locations of current limitations

At 2a3dc7a, `PlanetHunterPolicy.kt:109–114` uses scalar odd/even ≤3,
secondary <3, and complete supported-event repetition; the values are
existing conservative heuristics, not demonstrated population calibrations.
`HunterSurveyRunner.kt:1079–1089` applies these before the pixel review,
so a real secondary-veto planet does not reach that standard automatic
review. `HunterSurveyRunner.kt:1170–1197` requests spatial evidence
after passing numerical gates and records it as separate evidence in
a local review, not a confirmed planet or a gate-validated complete
astrophysical vetting. `HunterAutonomousVetting.kt:154–174` marks
spatial and field review diagnostic-only and caches the result under the
candidate checkpoint; unavailable responses must not be interpreted as clean.
`TessPixelAudit.kt:77–88,290–308` computes a selected-positive-pixel
offset and the descriptive state without a fitted position covariance.
`HunterAutonomousVetting.kt:210–248` explicitly reports field position
without epoch propagation, aperture proxy instead of actual PRF and unavailable
source-specific dilution. These limitations are confirmed by the numerical
results above; they are not claims of a hidden calibrated implementation.
No new admission criterion was introduced.
