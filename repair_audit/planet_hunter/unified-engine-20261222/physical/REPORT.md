# Unified review of recurring signals with a contrary morphology indicator

Source base: `41b97ea8611f9de1e632e61d0cf6e8ef1616deba`.
Scope is common evidence collection, not a new planet admission test.
No thresholds, weights, significance cutoffs, FAP/FPP or catalog data
are changed. No branch or external release action was taken here.

## Established implementation audit

- Original [DAVE at aea19a30d](https://github.com/exoplanetvetting/DAVE/tree/aea19a30d987b214fb4c0cf01aa733f127c411b9),
  MIT: `diffimg/tesscentroid.py` measures in/out-event centroid shifts
  and `diffimg/tessprf.py` concerns reference PRFs; model-shift samples
  different phases. A positive-pixel offset is not a PRF fit.
- Original [TRICERATOPS at d20875c](https://github.com/stevengiacalone/triceratops/tree/d20875c27d6761349cf032728bb4a59ec732a84d),
  MIT: the original `calc_depths` explicitly integrates a Gaussian PSF
  across aperture pixels with TESS-band source fluxes. Current function
  distinguishes already dilution-corrected PDCSAP from SAP; `calc_probs`
  integrates astrophysical scenarios and priors, not a detection FAP.
  The existing Kotlin capture helper is not a complete field model.
- [NASA DV original secondary modeling](https://github.com/nasa/kepler-pipeline/blob/master/source-code/matlab/dv/validate/mfiles/%40dvDataClass/perform_dv_secondary_modeling.m)
  and [TCERT documentation KSCI-19105](https://exoplanetarchive.ipac.caltech.edu/docs/KSCI-19105-001.pdf)
  use distinct weak-secondary and odd/even diagnostics and fit-quality
  cautions. NASA source is subject to its own NOSA/MathWorks conditions.
  The existing Hunter occultation physics is a conditional review, not
  transplanted NASA calibration.
- Original [batman quadratic code](https://github.com/lkreidberg/batman/blob/master/c_src/_quadratic_ld.c)
  GPLv3-or-later; [PyTransit quadratic code](https://github.com/hpparvi/PyTransit/blob/master/pytransit/models/ma_quadratic.py)
  file header GPLv3-or-later despite repository GPLv2 license text.
  Previously checked exact numerical radial-disk Kotlin model against
  batman 2.5.3 and PyTransit 2.14.0 on 8,712 finite-exposure synthetic
  geometry points (`individual-noise-20261222/geometry`); the existing
  geometry choices remain conditional and not marginal parameter errors.
  No upstream code or license-incompatible dependency is copied/bundled
  in this patch. Downloaded reference hashes are recorded separately.

## Narrow actual integration

In the frozen production code, a recurring first-pass native candidate
with a morphology veto returns from `HunterSurveyRunner.classify` before
the accepted-local-review spatial and external-catalog path. This includes
known genuine planetary secondary events as well as binary controls.
The existing physics review alone cannot distinguish them.

The patch reuses the same `HunterAutonomousVetting.review` function
and identical fixed-A ephemeris, original A/B product identities and
resource checkpoint path for **native first-pass terminal A/B eclipse-warning
cases that pass the existing independent B repeat policy**. This is a
scope restriction to contain the extra work, not a new statistical
threshold. Non-repeating warnings retain their prior physical review,
with the missing spatial test labeled explicitly. Other rejected candidates,
grouped exposure and residual model scopes are unchanged. The original
eclipse warning remains present and terminal, original review admission
still requires the exact same `failure == null`; no alerts, promotions
or masks are newly enabled. The ordinary local review also calls the same
shared spatial function. No independent vote or heuristic percentage.

The conditional occultation checkpoint now binds exact frozen ephemeris,
ordered source products/groups/SHA and all five supplied depth/error
measurements. It uses the existing atomic checkpoint and stage time,
storage, coroutine and current-session checks. Completed pixel/field/
physical stages can be reused after a work slice; failed/unavailable data
is retained with its original explicit scope, never a clean source check.
This does not change the campaign revision or restart previously
completed populations; the user-authorized unified campaign revision can
revisit them while preserving old history.

## Actual targeted JVM evidence

Three JUnit tests passed (standalone actual Kotlin scope and exact
identity function plus unchanged SHA/ephemeris primitives, not Android
Worker instrumentation). The 18 measured historical optical receipts
(16 earlier distinct independent objects plus two regression controls)
give six newly review-eligible morphology warnings in the 16-object
cohort: HATS-27 b, TOI-1181 b and four known EBs. HAT-P-7 b is an
additional regression case. Two non-repeated EBs remain physics-only.
The replay, using exact existing `PlanetHunterPolicy.passesVeto` and
the new scope function, reconstructs the morphology-stage route from the
committed receipts; it intentionally does not claim complete runner or
promotion replay. No disposition change. See `historical-route.tsv`.

## New real target-pixel challenge (not repetition of prior panel)

Only the four repeat-qualified warning targets from that cohort for
which previous spatial replay was absent were selected in advance
(`frozen-tpf.tsv` / `TPF_PROTOCOL.md`): HATS-27 plus three known EBs.
Eight new public MAST TPF downloaded, **386,709,120 bytes**, SHA-256
for every product matched; no invented observations. Exact unchanged
41b97ea Kotlin pixel source and original checksum/clock primitives
compiled and run. Six products parsed completely, 115,636 total rows,
79,590 quality-zero rows, 54 complete signal windows and 56 control
windows. Two products unavailable to the currently strict reader;
do not count those as clean negative controls.

|TIC / label|A/B complete signal windows|A/B centroid status|A/B offset px|
|---|---:|---|---|
|248111245 HATS-27 b|4 / 2|CONTROL_ALERT / INSUFFICIENT|0.404 / unavailable|
|278296621 known EB|6 / 6|NEAR_TARGET / NEAR_TARGET|0.146 / 0.137|
|305399325 known EB|unavailable|unsupported schema / unsupported schema|unavailable|
|364186087 known EB|18 / 18|NEAR_TARGET / NEAR_TARGET|0.176 / 0.118|

HATS-27 A control offset 1.439 px; B only 2 complete signal windows,
not sufficient for current method. No claim that a real planet is false.
Both completely processed EB cases remain near target, so localization
cannot clear a morphology veto. All offset-uncertainty entries are null.
A real newly identified unsupported shape for EB305399325 in both
sectors is exact **11×13** aperture, NAXIS1=2888 and TFORM5=143E;
current production `TessPixelAudit.kt:165` requires NAXIS1=2448 before
the later fixed 11×11 requirement. Error stack trace and raw FITS header
identifiers are retained. The download SHA and primary identity are
verified, but the strict parser rejected before verifying remaining HDUs.
This is a product-coverage limit, **not an invalid observation diagnosis**.
The unchanged-reader trial was preserved byte-identically. The separate
rectangular implementation and validation below then explicitly address
that product-coverage defect.

Previous pixel challenge's HAT-P-7, TOI-1181 and EB362259855 controls
are reused as existing evidence, not re-executed. Known EB178284729
remains near target with 10/10 fixed B and apparently planetary numerical
morphology; no new discrimination threshold is justified. No representative
independent false promotion denominator, local FAP, FPP, TESS PRF fit,
complete TESS-band neighbor roster with proper motions, physical shape/
timing posterior, or real end-to-end mobile Worker execution is claimed.

## Reproduction
`unified-physical.patch` applies relative to the frozen source.
`reproduce.sh` expects original repository checkout, Gradle8.11.1
library directory with Kotlin2.0.20 and provided JUnit classpath.
It compiles actual pure helper and immutable source excerpts, reruns
historical routing and, after reacquiring the eight pinned MAST products,
replays exact pixel source. `fetch-tpf.py` provides archive URLs;
compare hashes against original `tpf-receipts.tsv`. Large FITS and
upstream sources remain external, not bundled.

## Second, distinct engineering patch: verified rectangular TPF support

The identified 11×13 real products support a narrow schema correction,
not a science or threshold change. `rectangular-tpf.patch` applies
AFTER `unified-physical.patch`. Verified exact changes: dimensions from
TDIM5 with all five arrays in columns 4–8 agreeing; TFORM element counts
and NAXIS1 row size checked; 64-bit multiplication/positive axis and
resource checks before allocation; row length 28+20N bytes, FLUX start
16+4N and QUALITY start 16+20N; APERTURE axes must match and padded
image length computed separately from 2880-byte cosmic-ray blocks.
Identity, units, WCS reference convention, checksums, exact EOF, quality,
finite support, event-window selection, centroid statistic, controls,
and physical interpretation unchanged. Existing 1024 event count per
window plus a 16 MiB primitive accumulator/difference-image resource guard
(44 bytes per pixel/event across three sums/counts and difference) bound
memory without claiming scientific completeness. The vetting checkpoint
schema identity advances to v4 to avoid reusing earlier unsupported
results; old receipts are not rewritten.

Both EB305399325 TPF now fully accepted with all required checksums/EOF:
17,765 and 18,012 rows, 14,935 and 14,788 usable; 7/7 and 6/7 complete
signal/control windows, descriptive NEAR_TARGET offsets 0.0899573020
and 0.0316616020 px; no control offset; 35 and 33 optimal aperture pixels.
All other six previously accepted TPF result rows are exactly unchanged
byte-for-byte in field values (including HATS-27 alert/insufficient).
Combined eight now 151,413 total rows /109,313 quality-zero rows, 67 signal
and 70 control windows. All remain review-only and position uncertainty
null. Neither binary's classification nor any veto has changed.

Independent NumPy raw-array geometry and temporal difference calculation,
with analytic scipy Gaussian CDF aperture integral, matched both real
rectangular files: row/event/mask counts exact; max offset difference
4.29e-15 pixels and max capture-fraction difference 2.23e-16.
`rectangular-oracle.py` / `rectangular-oracle.tsv` reproduce the
comparison. This is numerical equivalence, not a calibrated centroid
uncertainty or actual dilution. Three new layout/centroid JUnit tests
(non-square, mismatched and unsafe header dimensions) plus four unchanged
pixel-control tests all passed, 7/7. The actual Android Worker and full
combined build are still the parent release verification, not claimed by
this isolated JVM experiment.
