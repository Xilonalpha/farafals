# Reference-first validation after 1711ea7

The app does not import outputs from this directory into detection gates.
A successful package installation or fit is different from independent
scientific validation, and feature feasibility is different from release.
Compare replay logs and exact products before deciding what to integrate.

## Finite acceptance and stop rules

1. **Input identity.** Before scores are inspected, pin the FITS SHA-256,
   product type/version, TIC/KIC, cadence, native time reference/scale, quality
   mask, column, flux normalization, and train/holdout role. Keep TESS BTJD
   and Kepler BKJD offsets explicit; never relabel weighted supersampled
   values as new observations. Log every exclusion and solver failure.
2. **Comparable outputs.** Preserve the initial period window, eligible
   targets and out-of-sample controls. Report the measured likelihood or
   score definition, period, duration and epoch, covered windows and
   any alias, with the original unrounded output. When a fixed grid,
   support or nuisance model changes, treat it as a different arm. Do not
   compare SDE, an uncalibrated signed residual statistic, MES and FAP as
   interchangeable. Different implementations on identical FITS show
   implementation independence, not new independent observations.
3. **Sensitivity and controls.** Freeze any next experiment's depth/period
   strata, stellar population, eligibility, support definition, multiple-search
   policy and coverage criteria first. Keep target-level splits across
   matched cadence and magnitude/noise strata. Report all injection
   attempts and clustered uncertainty; use equal injected phases across
   paired arms, known genuine planets and adjudicated confounds. Injections
   into real telemetry remain labeled synthetic. If a method degrades a
   known planet or admits a known eclipsing binary at an alias on the finite
   panel below, it is not eligible for production. A future study needs a
   new justified hypothesis and independent evidence, not adjusted criteria.
4. **Multiplanet/circumbinary.** First reproduce the author's exact code,
   initial states, parameters or posterior, data and metric with tool versions
   and units recorded. If only a subset is reproduced, name the subset.
   Score frozen predictions on distinct observations without recentring;
   report acquisition gaps and distinguish conjunction from observable
   stellar-disk occultation. A production joint fit requires an independently
   tested treatment of overlapping silhouettes, parameter uncertainty
   and predictive coverage. N-body agreement alone is an integration
   test, not a held-out transit recovery.
5. **Native acceptance.** Start with a pinned upstream source and dependency
   bill, including actual files compiled, license texts, notices, source-
   distribution requirements where applicable and attribution. Do not
   assume a PyPI wheel may be shipped with a closed-source Android build.
   An acceptable JNI proof compiles NDK/CMake for the app's required
   ABIs, validates malformed inputs and cancellation and compares against
   a high-precision reference on well-conditioned and difficult examples.
   Measure peak memory and latency on an actual ARM64 device before
   replacing Kotlin. Do not pass exceptions or unchecked external array
   lengths into native code. [Android ABI guide](https://developer.android.com/ndk/guides/abis),
   [JNI guidance](https://developer.android.com/training/articles/perf-jni).
6. **Storage and sources.** Use explicit snapshots, stable keys, bound
   materialization by pages, identical logical dedup/precedence and
   instrument process death and concurrent mutation. Report incomplete
   remote pagination, unavailable providers and cache separately.
   Confirm each supported Android API and visual configuration on the
   exact commit before release. [Android SQLite guidance](https://developer.android.com/topic/performance/sqlite-performance-best-practices).

## Reference execution scope

| Reference | What ran / what remains | Deployment decision |
|---|---|---|
| Astropy BLS, TLS and Wotan | Same SHA-pinned FITS cohorts, separate reference searches and holdout diagnostic. See the [TLS/Wotan experiment](../planet_hunter/REFERENCE_TLS_WOTAN_PANEL.md). | No gate change. Non-detection, unsupported duration and a failing dependency are different outcomes. |
| [celerite2](https://github.com/exoplanet-dev/celerite2) v0.3.2 | [12-FITS white vs SHO replay and upstream C++ dense control](../planet_hunter/CELERITE2_NATIVE_FEASIBILITY.md). GP trained on discovery, evaluated on different sectors. | Known WASP‑18 b is attenuated in the chosen GP arm; do not activate. MIT upstream, pin/inspect Eigen/MIT/MPL notices; host C++ test only. |
| [batman](https://github.com/lkreidberg/batman) 2.5.3 | [Same TOI‑270 S30/S32 against upstream photometric kernel](../planet_hunter/TOI270_EXTERNAL_TRANSIT_REFERENCE.md). Direction of all 18 comparisons reproduced; nominal c failed. | No overlap or new-epoch claim. GPLv3 wheel used only as research reference. No bundled code. |
| [EXOFASTv2](https://exofop.ipac.caltech.edu/tess/EXOFASTv2.php) | Input BJD/flux/error validated; upstream launcher exited 127, IDL not installed. No posterior or fit ran. ExoFOP's published product also uses inputs beyond the TESS FITS alone. | BSD-3-Clause program is distinct from proprietary runtime and installer. Do not assume Android distribution permission or output equivalence. |
| [REBOUND](https://github.com/hannorein/rebound) IAS15 / [STANLEY](https://doi.org/10.3847/1538-3881/abeab1) | Upstream integrator/timing component tests; frozen finite-mass holdout and full original survey pipeline are distinct. See the [official-integrator comparison](../planet_hunter/UPSTREAM_CIRCUMBINARY_REPLAY.md). | Host checks are not valid prediction or licensed Android integration. Keep external reference. |
| [TOI-1338 published photodynamics](https://doi.org/10.3847/1538-3881/ad4a60) | Without the exact full execution/posterior, comparison of finite-mass or timing arms is not an end-to-end reproduction. | No acceptance or mobile decision. |
| [Kepler DR25](https://exoplanetarchive.ipac.caltech.edu/docs/KeplerSimulated.html) | [10 official archive result tables, exact checksums and two replay runs](DR25_PROTOCOL.md). Three partial-versus-header disclosures; undocumented raw recovery code analyzed separately. | Archive simulation controls, not TESS calibration. No population FAP from these tables. |
| [NASA TESS SPOC](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html) | Existing app imports correctly associated archived DV significance only. Current reference tests do not rerun TPS/SES/MES/bootstrap. | No local FAP or propagation from physically different archives. |

## Do not confuse the two TOI‑1338 models

The [2020 Kostov et al. paper](https://doi.org/10.3847/1538-3881/ab8a48)
fit an ELC model. The [2024 Wang & Liu paper, §III.1–2](https://arxiv.org/html/2404.18415v1#S3)
used REBOUND/IAS15, batman, eclipse/transit photometry, HARPS and ESPRESSO RVs
with instrument-specific shifts, light-travel corrections and DE-MCMC
sampling. Using the same package for older fixed dynamics is not a replay of
the 2024 joint fit. Its individual fitted values are not interchangeable with
an identified complete joint posterior and frozen inputs. The previous
TOI-1338 S27 timing observation is a holdout for the older frozen model,
not independent of all 2024 literature results.

## What the discrepancies isolate

- The detailed TLS run exposes an empty grid on TOI-561 and Proxima, and
  a short-duration support failure for the grazing EB quarter alias. The
  follow-on uses fixed NASA stellar parameters without opening holdout
  flux: TLS's adopted three-stellar-radii floor for TOI-561 remains about
  0.519 d, above the search window. For Proxima the 54 preliminary
  native points trigger TLS's 100-point solar fallback, emptying this
  narrower window. These are method-domain mismatches, not evidence that
  the stars have no signal. Wotan can also strengthen an ambiguous AU Mic
  feature.
- The celerite2 arm controls white versus SHO covariance given the same
  ephemerides. A better held-out out-of-transit likelihood can coexist
  with substantially worse depth recovery. It does not isolate a universal
  bias of Gaussian processes from this SHO/training/masking choice.
- The batman comparison changes only the transit kernel and checks
  exposure quadrature. Its signs agree with the prior template; the c
  mismatch is not fixed by changing the kernel on those two sectors.
- Two independent integrators match closely, while the TOI-1338
  frozen timing misses a genuine observed transit. Matching the STANLEY
  component using the massless assumption explains an implementation/model
  difference, not the physical cause of the residual against TESS.
- DR25 archive depth-stratified tables describe **published flags for
  simulated injections**, not TESS sensitivity curves. The TESS panel is
  intentionally small and cannot estimate mission-wide completeness.

## 21 December follow-up — WASP-18 b timing sensitivity

[Runnable comparison](../planet_hunter/replay-wasp18-timing.py) and
[all outputs](../planet_hunter/wasp18-timing-results.txt). Use Python 3.11,
NumPy 2.3.5, Astropy 8.0.3 and celerite2 0.3.2, with one BLAS thread:

    OPENBLAS_NUM_THREADS=1 python repair_audit/planet_hunter/replay-wasp18-timing.py /tmp/wasp18

The existing MAST downloader checks all three TIC 100100827 SHA-256 values
in [the product list](../planet_hunter/kotlin-coherent-control-products.tsv),
HDU checksums, identity, cadence and time basis. The unmodified S2/S3
out-of-transit selection recovers the original kernel grid choices. S29 was
previously inspected, so this is a retrospective mechanism diagnostic.
Hypothesis: weighting by inverse covariance is particularly sensitive to timing
mismatch. Keep S29 flux, uncertainties, duration, trapezoid, normalization,
kernel parameters and nuisance regressors fixed. Compare two timing sources.
The external pair is from Cortés-Zuleta et al. (2020), not optimized on S29.
[Archived NASA row](../planet_hunter/wasp18-ps-cortes-zuleta.json) from
[ps TAP](https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=select+pl_name%2Cpl_orbper%2Cpl_tranmid%2Cpl_tsystemref%2Cpl_tranmiderr1%2Cpl_orbpererr1%2Cpl_refname+from+ps+where+pl_name%3D%27WASP-18+b%27+and+pl_tranmid+between+2456740+and+2456741&format=json).
Convert BJD-TDB to BTJD by subtracting 2457000. Original shadow centers
are late by 49.61–51.19 min at the nearest edge cycles.

| Timing | White fit (ppm) | SHO fit (ppm) |
| --- | ---: | ---: |
| Original local refinement | 6537.97 | 85.49 |
| Published period and epoch | 11032.00 | 7678.64 |

With a synthetic copy of the exact template displaced by 20 minutes, the
original white estimator retains 82% of its amplitude and SHO retains 45%.
At the published timing the signed projections onto the original estimator
are 0.443 and −0.086. This isolates an interaction between timing error and
covariance weighting. It does not explain the full remaining difference.
The +1/8-cycle SHO control still gives 1098 ppm. Conditional errors in the
output assume fixed template and covariance, excluding uncertainty in both.
Keep the original failed validation, do not choose a best offset from S29,
and do not use published answers as inputs to a blind detection test.
No FAP, threshold adjustment or Android algorithm activation follows.

## External reference licenses

GitHub license API, 21 December 2026. SHA values identify license blobs,
not released binaries. These are top-level classifications only.

| Repository | SPDX reported | Git blob |
| --- | --- | --- |
| [juliet](https://github.com/nespinoza/juliet/blob/master/LICENSE) | MIT | da826f606aae3efa7219206827a8544f808339b8 |
| [allesfitter](https://github.com/MNGuenther/allesfitter/blob/master/LICENSE.txt) | MIT | bef23fe9b62fcb1496778d346873ba84ee599ec4 |
| [wotan](https://github.com/hippke/wotan/blob/master/LICENSE) | MIT | 40e16d18f4c13513ef4909a3dacaf4d0d0434a05 |
| [tls](https://github.com/hippke/tls/blob/master/LICENSE) | MIT | 9e185b97eccecd0f454e8b08bb3ad196f4096759 |
| [rebound](https://github.com/hannorein/rebound/blob/main/LICENSE) | GPL-3.0 | 94a9ed024d3859793618152ea559a168bbcbb5e2 |
| [batman](https://github.com/lkreidberg/batman/blob/master/LICENSE.txt) | GPL-3.0 | 94a9ed024d3859793618152ea559a168bbcbb5e2 |
| [celerite2](https://github.com/exoplanet-dev/celerite2/blob/main/LICENSE) | MIT | 1dca4c4f98a6371a2c2b7b7212f2aa16d80f6b2a |

Use juliet for an external joint transit/RV and GP comparison or allesfitter
for a multi-body light-curve and RV comparison. Neither was executed here.
Both need matched priors, cadence integration, passbands, time standards,
instrument offsets, samplers and posterior checks before comparison with
EXOFASTv2. The MIT notices on the wrappers do not resolve redistribution
of compiled dependencies. No reference package has been added to the APK.
For celerite2, a potential JNI boundary is one complete array solve per
sector, with native heap measurements, ABI and 16 KiB tests and a pinned
Eigen notice audit before shipping. The numerical discrepancy above remains
a reason to defer deployment regardless of speed.

## 21 December follow-up — TIC 53847727

A pooled, positive depth can hide empty alternate events. Run
`python repair_audit/planet_hunter/replay-quarter-alias.py /tmp/wasp18`
in the environment above. The script reuses the recorded raw BLS and Kotlin
solutions and the same SHA-pinned S17/S57/S84 products and matched windows.
Partition event indices modulo four, without fitting any new timing. Recombine
the counts and verify the original S84 depth before interpreting groups.
[All groups and half-period controls](../planet_hunter/quarter-alias-results.txt).

For S84 the Kotlin solution gives 361.43 ppm over 26 bracketed events.
Class depths in index order are 39.75, 6824.30, −38.02, 6472.42 ppm
(6, 6, 7, 7 bracketed events). The two large groups also occur in S17 and
S57. The displaced S84 controls range from −76.75 to +19.05 ppm.
The pooled inverse-variance weighted fit obscures the alternating pattern.
An apparent recurrence every 0.75276 d therefore does not describe equal
dips at every predicted cycle. This case alone cannot establish the binary
period, a universal rejection rule or the completeness of a vetting test.
The production matcher and binary catalog gate remain unchanged. The
existing failed 75 ppm and short-duration controls are retained.

## 22 December compiled-engine reference follow-up

[Reference supplement](20261222/README.md) includes all 21 limit mappings,
direct upstream celerite2 OU (168 exact fit comparisons), TLS with published
stellar parameters, DAVE C++ modshift and Lightkurve (52 FITS). One new correct
short-period known target recovered after separate reference detrending, but
one binary control also passed numerical gates; no production algorithm
promotion, FAP or release authorization. No prior experiment silently replaced.
