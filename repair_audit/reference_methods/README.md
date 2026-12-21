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
