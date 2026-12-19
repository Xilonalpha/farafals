# SINTESYS / SYNTHESIS — Android scientific research platform

Developed by **XilonDev**. Current status: **integration release candidate, not a scientifically certified production release** (18 December 2026).

SINTESYS is an Android application for astronomical data exploration, photometric transit searches, catalog cross-matching and evidence-based candidate review. Its purpose is to support research, not to automatically certify new planets.

**Android requirement:** Android 11 or later (`minSdk 30`). The app compiles against and targets API 36. Instrumentation covers APIs 30–36, with focused visual runs on Android 14–16. Earlier Android 10 evidence is historical and does not establish that the memory issue was fixed.

## Integration evidence and reproduction

**Final cumulative lot:** [scientific and UI scope](repair_audit/final_release/lot2/REVIEW.md) · [exoplanet archive and dashboard validation](repair_audit/EXOPLANET_ARCHIVE_VALIDATION.md) · [Terra data feeds](repair_audit/TERRA_TELEMETRY_VALIDATION.md) · [Terra model limits](repair_audit/TERRA_MODEL_AUDIT.md). No false-alarm probability is shipped without an independently adjudicated control cohort.

[Second cumulative verification lot](repair_audit/final_release/lot2/REVIEW.md) · [External evidence and access conditions](repair_audit/final_release/lot2/EXTERNAL_BLOCKERS.md).

[Release-candidate evidence and scope](repair_audit/final_release/REVIEW.md) · [Disposition of the 14 dependency recommendations](repair_audit/final_release/DEPENDENCIES.md) · [Six-product MAST replay and FAP gate](repair_audit/residual_replay/fap_protocol.md#held-out-evidence-gate-and-six-fresh-mast-downloads)

The transit planner now requires an explicit NASA BJD-TDB epoch and matching source references for epoch and period. The planner's local times still use a heliocentric screening approximation. They are **not** precision barycentric predictions. Individual and survey calibrated FAP are unavailable in the app and exports. The observed trial archive is diagnostic evidence, not an alarm-rate estimate.

[Screen and engine provenance review](repair_audit/SCREEN_REVIEW.md) covers local inputs, online requests, model outputs and remaining calibration limits.

[Review record for 6434077 and subsequent parser changes](repair_audit/RC123_REVIEW.md). All six services responded in that baseline probe. See the same-commit Actions reports for the current candidate.

On revision [100cc35](https://github.com/Xilonalpha/farafals/commit/100cc35e5c111a8f1bf254c4c4e106c60e31de27), [debug build, JVM tests and lint](https://github.com/Xilonalpha/farafals/actions/runs/50368451154) passed on retry. [Five device tests per emulator](https://github.com/Xilonalpha/farafals/actions/runs/50368451123) passed on API 29 and 35. The sector 3 regression exercises the production CSV writer on the JVM and the full bundle on Android, rendering every PDF page. [WASP-126 and TOI-663](https://github.com/Xilonalpha/farafals/actions/runs/50368451181) passed with pinned MAST products. For newer revisions check the matching [branch runs](https://github.com/Xilonalpha/farafals/actions?query=branch%3Aintegration-rc123).

The 60 arcsec screen covers SIMBAD, Gaia DR3, AAVSO VSX and ASAS-SN via VizieR for the latter three, Exoplanet.eu CSV and ESO ObsCore. Expand each service in vetting for its request, time and returned values. The [live workflow](.github/workflows/international-catalog-probe.yml) invokes the production Kotlin code on TOI-700. The initial CI probe received five service responses and could not reach SIMBAD. Local Kotlin parsing of captured responses yielded 5 SIMBAD, 25 Gaia, 1 VSX, 0 ASAS-SN, 4 Exoplanet.eu and 50 retained ESO rows (truncated). These are time-dependent positions and pointings. An empty cone cannot establish novelty. Check [CDS service and mirror coverage](https://simbad.cds.unistra.fr/) before relying on catalog freshness.

The [unreviewed cohort audit](repair_audit/residual_replay/fap_protocol.md) covered 20 distinct targets, 64,047 grouped residual samples and 22 production search passes. None of these targets has an independent negative label in the artifact. Both individual and survey FAP remain unavailable.

[Run 50370084830](https://github.com/Xilonalpha/farafals/actions/runs/50370084830) recorded 405 production Kotlin search passes across all 179 benchmark products. Seventeen products required one pass, 98 required two and 64 required three. The 226 additional passes are dependent. This benchmark is separate from the 20 unreviewed control candidates. The [observational regression](https://github.com/Xilonalpha/farafals/actions/runs/50370084901) also passed. Run `bash repair_audit/verify108.sh` with Python and NumPy for historical offline checks.

## Calibration correction

**Do not use the historical 0.1583% as an alarm rate.** The original control generator reflected zero-centred residuals about one, injecting artificial steps. The archived count is preserved for traceability. The corrected harness checks absolute residuals, timestamps and uncertainties. The application detection threshold is unchanged. Individual and survey false-alarm probabilities remain unavailable.

## Current validation evidence

[Independent review brief and device checklist](repair_audit/wasp126/REVIEW.md) · [Real MAST Kotlin regression](.github/workflows/wasp126.yml)

Local sector 98 reproduction for WASP-126 b read the full 101,220,480-byte TPF. Of 41,332 rows, 25,341 passed quality and finiteness checks. BLS used 3,171 grouped samples and returned 3.288894 days. The 0.2402 pixel difference-image offset is a screening diagnostic. On 18 December the developer reported a successful physical-phone run with 25,341 accepted cadences, nine transit windows, nine control windows and 0.24 pixel offset. The installed commit was not recorded. This confirms that observation on one device. The TIC-level eclipsing-binary catalog warning does not classify the observed event. The [179-product JVM replay](repair_audit/residual_replay/README.md) includes the revised residual search.

### Residual search regression

The same Kotlin masking routine now drives the Android search and the [five-sector TOI-663 regression](repair_audit/wasp126/toi663.sha256). Local replay recovered three distinct periods near 2.6, 4.7 and 7.1 days in sectors 9, 62, 89 and 100. Sector 35 yielded only the shortest period. Sector 100 recovered the middle period first. WASP-126 sector 98 retained no additional peak. This targeted regression cannot measure population completeness.

The screen, PDF and CSV expose the retained residual ephemerides. For each earlier peak, the diagnostic reports the period ratio and the absolute difference between the higher frequency and the nearest integer multiple of the lower frequency, multiplied by the observing span. Small drift warrants phase and window-function checks. It does not establish a harmonic or a planet. The statistic does not veto peaks or assign a false-alarm probability.

### Independent sector timing check

For TOI-663 the selected short-period BLS epochs in sectors 89 and 100 differ by 356.046863 days. The production stitching engine tested 200 integer cycle counts. The minimum unweighted sum of squared timing residuals against sectors 9, 35 and 62 occurred at 137 cycles, giving 2.598882215 days. The respective observed-minus-calculated offsets were −22.01, −2.65 and −21.26 minutes. This is a known-period regression. The short-period peak was identified using a 2.60-day reference, so this does not demonstrate blind discovery. The Android isolated-dip path uses different epoch selection. No aliases are ruled out by coverage alone.

[Catalog index check](repair_audit/residual_replay/check_index.py) examined all 100 compressed shards. It found 1,644,081 product names for 574,947 TICs spanning 100 sectors, including all 179 replay files. This checks identifier format and placement. Live availability must be checked at download time.

[Control period check](repair_audit/residual_replay/period_leakage.py) counts transformed signals near catalog periods and their half and double periods. For the 12-hour holdout draw, six of 120 products had a flagged peak within 1% of the catalog period and ten near twice the period. These descriptive coincidences can arise from real signal fragments or chance. They do not establish a null population.

## Implemented capabilities

- XILON Discovery: TESS/MAST DV and FITS photometry, period search, transit diagnostics and catalog comparison.
- FITS parsing, detrending, BLS period search and supported-epoch checks; exploratory residual searches for additional signals.
- Catalog cross-matching with NASA Exoplanet Archive and Gaia neighborhood vetting; unavailable or incomplete evidence must remain distinguishable from a passed check.
- Derived stellar and planetary parameters, with estimates distinct from direct measurements.
- Sky visualization and JPL Horizons ephemeris integration.
- Optional external AI assistance. Scientific dossiers retain deterministic results; external AI recommendations are restricted to predefined follow-up actions.
- Internal research dossiers and tabular exports. ExoFOP submission compatibility is not certified.

## Measured scientific results

| Experiment | Recorded result |
|---|---|
| Initial selected deep, short-period TESS sample | 56/59 periods recovered within 1% after parser repair |
| Second sample: confirmed planet hosts | 57/60 period matches within 1%; 58/60 significant periodic signals |
| Second sample: catalog FP events | 44/60 period matches within 1%; 48/60 significant periodic signals |
| Second sample parser comparison | 120/120 matching accepted row counts |
| Historical inversion | 14/120, also reproduced after zero-centred inversion |
| [100 block-sign draws per product](https://github.com/Xilonalpha/farafals/actions/runs/50292305537) | 19/12,000 archived. INVALID control centring, withdrawn from scientific use |
| Ten seeded 12-hour block-sign realizations | 1/1200 historical. Excluded pending corrected replay |

These are selected observational samples and diagnostic transformations, not survey-wide sensitivity, specificity or calibrated false-alarm probabilities. Repeated controls are dependent. Catalog false positives may contain real periodic astrophysical signals. No new planet confirmation or claim of algorithmic superiority is established by these experiments.

Reproduction instructions, manifests, limitations and recorded outputs:
- [Observed TESS benchmark](repair_audit/rc123_observed/README.md)
- [Second sample and controls](repair_audit/rc123_observed/holdout/README.md)
- [Control experiment CI](https://github.com/Xilonalpha/farafals/actions/runs/50286003205)

## Android build and verification

- Application ID: `com.syntesys` (debug suffix `.debug`)
- Version: 7.1, default version code 71
- Android API 26 minimum; compile and target SDK 36
- Kotlin, Jetpack Compose, Room, Hilt, WorkManager, Retrofit and OkHttp
- CI uses JDK 21 and the repository Gradle wrapper.

Open the repository in Android Studio with SDK 36 installed, or run:

```sh
bash ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Debug APKs and verification reports are published by [GitHub Actions](https://github.com/Xilonalpha/farafals/actions). Use only artifacts from successful runs. Do not commit API keys or release signing credentials. Release signing uses the RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS and RELEASE_KEY_PASSWORD environment variables.

## Release gates still open

- Live ESA TAP cone audit passed for DR3 (23 sources) and DR4 (25 sources) in one 60-arcsec field on 18 December 2026 ([CI evidence](https://github.com/Xilonalpha/farafals/actions/runs/50291837476)). Remaining: Android end-to-end Gaia validation, incomplete-data handling and broader field coverage.
- Establish a defensible null calibration covering the full search, including residual passes.
- Extend the five-sector timing check to additional systems and test isolated events with independently measured uncertainties.
- Inspect exported layout and sharing on a physical device. Verify official ExoFOP requirements before submission.
- Complete cumulative Android CI and physical-device regression testing on the final revision.

The working branch is `integration-rc123`. Earlier successful CI runs do not certify subsequent commits. The latest corrections require their own passing checks. The main branch is not to be merged until release gates are reviewed.

Historical audit reports: [Lot 113](repair_audit/lot113/REPORT.md), [Lot 114](repair_audit/lot114/REPORT.md).
