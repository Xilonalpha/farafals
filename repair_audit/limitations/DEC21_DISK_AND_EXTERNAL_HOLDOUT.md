# Combined catalogue and expanded external controls

Cumulative work from `0434f19`. This checkpoint does not close the release gate
or turn a validation sample into a survey result.

| File / path | Read and checked behavior | Remaining limit |
|---|---|---|
| `ExoplanetCatalogRepository.kt` and `NasaArchiveDiskSnapshot.kt` | Dashboard opens one pinned official disk snapshot, checks framing/table counts/generation and stages raw TOI IDs. Missing or corrupt pinned data fails the combined chart rather than silently dropping official coverage. | Legacy archive list, online refresh and PureTIC source retain existing materialization. |
| `MixedCatalogDiskJoin.kt` | Provider precedence is exact planet/event, not a blanket host merge. The anonymous PureTIC host rule is retained. The cursor is consumed within its lifetime; errors do not publish partial charts. | Temporary join; no common transaction across live NASA/Room updates. |
| `MixedDashboardDiskChart.kt` and `ExoplanetDashboardScreen.kt` | Both matrices count all delivered rows with explicit missing cells. Every eligible individual point is seekable; a fixed UI page size is not a scientific population cut. | Disposable chart index; a process restart rebuilds. Emulator visualization is a separate acceptance gate. |
| `SimbadTapApi.kt`, `InvestigationCatalogPaging.kt`, `InvestigationSesame.kt`, `SynthesisRepository.kt`, `InvestigationViewModel.kt` | Scoped durable SIMBAD TAP pages, a fresh count and a single provider per assembled scope. Separate exact CDS Sesame named-position evidence when full TAP fails. See [proof and caveats](../catalog_limits/SIMBAD_INVESTIGATION_DISK_AND_SESAME.md). | The full live TAP result was not restored in provider probes. Named resolver availability does not clear the international live catalogue test. |
| [TESS index](../planet_hunter/TESS_TARGET_COVERAGE.md) | 28 completed official CAOM pages, matching 128 returned rows in a separate request shape; 106 exact standard/fast metadata records reconciled. | Scope is seven TICs, not discovery coverage or validation of all sector combinations. |
| [Coherent search](../planet_hunter/COHERENT_MATCHED_AUDIT.md) | 15 official SPOC files and 45 checked HDUs; five held-out epochs, four new for these replays. A common discovery fit helps GJ 367 and TOI-6255, worsens TOI-6324, and overestimates LHS 3844 depth. The second discovery sector can carry phase-coherent evidence even without a standalone seed. | Independent implementation, known-target controls, not a population-wide performance guarantee or a validated production selector. |
| [Local overlap](../planet_hunter/LOCAL_BLOCK_OVERLAP.md) | Four real holdout FITS exposures with independent fit and paired synthetic recovery; real controls do not establish sub-100 ppm sensitivity. | No adjudicated null cohort, calibrated FAP, or physical overlap pipeline. |
| [Kepler-47](../planet_hunter/KEPLER47_PHYSICAL_FORECAST.md) | No late-time fit; geometric integrations from frozen early estimates miss later measured events by more than reported event errors. Independent FITS verifies available cadence. | Joint orbital covariance and finite-body photometric validation remain open. |
| CI | Existing workflows, selectors, checks and limits remain enabled; gate requires the exact SHA rather than an older successful build. | No claim of release readiness from a local APK or a queued run. |

Semantic review applies only to these paths and invariants, not every Kotlin
file or entire astronomy integration. No production search gates, alert
thresholds or false-alarm probabilities are changed.
