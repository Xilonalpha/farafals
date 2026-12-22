# Secondary eclipse interpretation: independent physical review, December 22

Base ae1a73a. New hypothesis: a secondary eclipse may be detectable in a real
irradiated planet (not necessarily an eclipsing stellar binary). Test a finite
independent hot-giant/control population, without changing Hunter's acceptance
rules or any planet catalogue. NASA SPOC and local FAP remain separate.

## Upstream method and provenance

Reviewed Twicken et al. 2018 [Kepler DV](https://doi.org/10.1088/1538-3873/aab694),
the original NASA Kepler SOC source
[`perform_dv_secondary_modeling.m`](https://github.com/nasa/kepler-pipeline/blob/master/source-code/matlab/dv/validate/mfiles/%40dvDataClass/perform_dv_secondary_modeling.m)
and `compute_equilibrium_temperature_value.m`; and Thompson et al. 2018
[DR25 Robovetter](https://doi.org/10.3847/1538-4365/aab4f9), original
[`Kepler-RoboVetter-DR25.cpp`](https://github.com/nasa/kepler-robovetter/blob/master/Kepler-RoboVetter-DR25.cpp)
lines 664–695. NASA Open Source Agreement 1.3 source is not incorporated.
Their weak-secondary diagnostic reflects two limiting interpretations,
A_g = D(a/Rp)^2 and T_bol = T_star (D/(Rp/Rstar)^2)^1/4. The Kepler
pipeline computes Gaussian comparison significances from DV parameter
covariance; Hunter does **not** copy those significances or assert their
calibration for TESS. The DR25 exception also requires positive Ag <1,
radius <30 Earth radii, secondary <10% of primary, and fitted impact b<0.95.
These are published Kepler criteria, not automatically valid TESS thresholds.
Hunter lacks a fitted b and A timing/depth covariance; the full rule cannot
be evaluated. The three scalar conditions are recorded only as a review.

The Kotlin physical review uses A-frozen BLS timing and a *conditional* box
radius ratio sqrt(primary depth) rather than a measured physical radius.
Compute a from primary stellar mass and period (negligible companion mass
assumption), no published planet period/radius supplied to detection. For
the actual TESS bandpass, integrate the public [NASA HEASARC instrument
response v2.0](https://heasarc.gsfc.nasa.gov/docs/tess/data/tess-response-function-v2.0.csv)
with photon-weighted Planck radiation, and invert for a conditional
blackbody brightness temperature. The bolometric DV proxy and TESS
brightness temperature are strictly separate. For intuition only, quote
the sum of zero-Bond-albedo dayside no-redistribution blackbody (f=2/3, [Cowan & Agol 2011](https://arxiv.org/abs/1001.0012))
and separate Ag=1 reflection; this deliberately generous illustrative
envelope is **not a universal physics exclusion bound**. Real atmospheric
spectra, dilution, eccentricity, geometry, and uncertainty can differ.
The rectangular albedo error excursion uses B-reported depth error and TIC
stellar mass/radius errors, holding A box depth and period fixed. It is
not a confidence interval; missing errors return unknown. No FAP, FPP,
probability or independent planet confirmation follows.

The independent MAST TIC query used exact TIC identity and returned 18/18
rows (snapshot version 20190415), with missing stellar uncertainties left
missing. Source and query receipt preserved. The production integration
now enriches *unpromoted* first-pass native A/B eclipse-warning reports
with TIC-based physics; no gate or mask is changed. Catalog associations
computed by Hunter before the rejection are preserved explicitly as
post-detection associations, not independent validation. No edit in the
shared Exoplanet Archive/catalog pipeline.

## Frozen cohort and result

Prior controls HAT-P-7 b and detached EB TIC178284729 plus 16 independent
TIC. Study stratum only: 8 transiting hot giants (catalogue radius >=8 Earth,
Teq>=1500K, period 0.6–8 d), 4 detached and 4 other EBs; SHA-ranked
before FITS download among eligible new adjacent-sector TIC, excluding
previous three cohorts and known opposite labels. 36 actual SHA-pinned
120s SPOC light curve FITS, all parsed in the exact Kotlin numerical route.
Catalogued orbital parameters are used only for the study label and
post-search comparison, never as initial search values. A blind standard
grid; fixed B ephemeris and unchanged acceptance criteria.

|Independent cohort|Correct blind period|A qualified|All current numerical filters|
|---|---:|---:|---:|
|Hot giants (8)|7/8|7/8|4/8|
|EB (8)|not a planet criterion|7/8|0/8|

One new target, TOI-1181 b, repeats 12/12 B events with zero controls,
passes odd/even on A and B, yet fails only B secondary SNR (3.35029).
A blind P=2.102847 d versus catalogue 2.103189 d. A fitted box depth
6037.18 ppm, B secondary 138.824±41.436 ppm (existing heuristic
error), conditional Ag=0.3263; reported-error excursion 0.1894–0.5072
at fixed A box and period. HAT-P-7 b repeats 8/8 B, zero controls,
B secondary SNR3.61092 and 216.877±60.061 ppm; Ag=0.5711,
conditional excursion 0.3390–0.8756. HAT-P-7 genuine optical occultation
is published by [Wong et al. 2021](https://doi.org/10.3847/1538-3881/ac0c7d).
Both meet the three DR25 scalar subcriteria, but fitted impact is missing,
so these are review-only, not passed complete DR25 tests.

New hot-giant baseline 4/8; adding the partial occultation review would
identify one extra physically plausible *investigation* (5/8), not an
extra validated detection. All 8 new EB fail the scalar subcriteria or
lack estimable positive secondary. Importantly, TIC362259855 EB repeats
29/29 with zero controls, A/B odd-even pass, and its conditional
reflection-only Ag=0.9319 (<1), yet secondary/primary≈31% and
A/B secondary SNR20.10/16.58. It is also below the illustrative
thermal+reflection envelope. **Albedo/envelope alone would be unsafe.**
The existing EB veto and catalogue safeguards remain active. Old
TIC178284729 still passes numerical checks without an observed
positive secondary; no secondary test can resolve every false positive.
No new auto-promotion, no gain in validated sensitivity claimed.

## Reproduction and tests

The production numerical helper is replayed with original FITS and fixed
response. The independent Python scalar/Planck oracle agrees for 60
values (54 new +6 controls), maximum scaled discrepancy |delta|/max(1,|reference|) <3.4e-15.
The first standalone Kotlin JUnit run has 3/3 tests. Exact source paths,
FITS hashes, pinned metadata and raw receipts are retained. The next
scientifically justified step is A-only physical impact inference with
stellar/limb-darkening constraints and a validated held-out discriminator,
not relaxing current secondary thresholds. No arbitrary statistical
threshold or borrowed FAP was introduced.

## Conditional A-only impact pilot (research, not production admission)

After the predeclared cohort result, investigated two secondary-veto
planet cases and two representative known EBs as a targeted diagnostic.
These four are not a fresh validation cohort. Using the previously
batman/PyTransit-checked physical model, set a/R from the nominal TIC
star mass/radius and frozen A orbital period. Hold epoch fixed to A.
Evaluate an explicitly finite geometry lattice (radius ratio from
0.75–2 times sqrt(A box depth), impact 0–1.1 at spacing 0.1 where physically
valid), both uniform and specified conditional quadratic limb darkening.
Contact duration follows circular geometry; amplitude is the actual
k² times normalized transit template. Fit A-only using the A-selected
OU covariance, profile nuisance intercept/slope; evaluate the A-selected
shape unchanged in B. 830 conditional fits in 35.3 seconds (host).

|TIC / object|Best conditional b, quadratic|A delta log likelihood vs flat|B delta log likelihood vs flat|
|---|---:|---:|---:|
|424865156 HAT-P-7 b|0.6|15049.35|9602.90|
|229510866 TOI-1181 b|0.5|9484.00|9130.09|
|362259855 known EB|0.8|318.76|441.26|
|178284729 known EB|0.8|5616.59|6249.17|

The stellar prior and limb darkening are conditional, the grid is coarse,
the A ephemeris is not refined and there is no uncertainty interval for b.
Both EBs also have b<0.95 and positive independent B model contrast.
This illustrates why even the physical shape and repeat evidence cannot
alone establish planetary identity. Do not equate any of these likelihood
contrasts with FAP. The A-only shape fit is kept as a research pilot; a
genuinely fitted geometry with uncertainty and independent population
validation remains necessary before a promotion change.

The single-target MAST request identical to the new Hunter route was also
executed for TIC229510866 and returned one exact identity with mass, radius,
temperature and reported errors. This verifies the actual service schema
but is not an Android device network test.

The new physical receipt specifically interprets the legacy fixed phase
0.5 secondary contrast; the A-nominated arbitrary-phase secondary scan
from the preceding lot remains separate and unchanged. Eccentric orbits
may put the actual occultation at other phases. This is a declared scope,
not a reason to reject such a system.

Both 16-target and two-control replay outputs were byte-identical using the
actual Gradle-compiled production science classes. Final Gradle full
JVM 734/734, 191 suites, zero failures/errors/skips. Android instrumentation
compiled, debug APK assembled and APK v2 signature and embedded response
SHA-256 verified. Device execution and a general TESS promotion calibration
remain unverified. See APK_RECEIPT.txt and final-test-run.tsv.
