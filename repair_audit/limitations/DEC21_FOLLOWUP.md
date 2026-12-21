# December 21 cumulative audit follow-up

Baseline: `d6c3cc24d950f09cf81d6bc9dbc85a1b33289fac`.
This register records decisions on the changed paths. It is not a full
semantic sign-off for every Kotlin source, or proof of a release-ready APK.

| Path reviewed | Result verified | Remaining scope |
|---|---|---|
| `TessToiSurveyPage.kt`, `TessArchiveSurveyRepository.kt`, `TessSurveyScannerWorker.kt` | Independent NASA TAP replay found **918/918** eligible rows, up from 838: seven disjoint intervals with leaf counts 130, 120, 193, 124, 140, 112 and 99. Production checkpoint advances only after count, key and membership validation. Six isolated Kotlin tests passed. | This is catalogue polling for an explicit criterion, not blind FITS search. WorkManager path awaits Android verification. Concurrent NASA catalogue edits can cause a restart, not an assertion of a snapshot. |
| `NasaArchiveCatalogIngest.kt`, `NasaArchiveDiskSpool.kt`, `NasaArchiveDiskSnapshot.kt`, `ExoplanetCatalogRepository.kt` | Stages verified pages on disk without a fixed 100,000-row cap. Interrupted or rejected staging preserves the prior snapshot. Twelve Kotlin tests and a repository success-then-incomplete fixture passed. The >100,000 data-volume fixture is synthetic. | The merged display/restore still require admitting a complete list into RAM. Byte/heap resources and restart rather than TOI-style durable resume remain explicit. |
| `InvestigationArchiveWriter.kt`, `InvestigationCatalogPaging.kt`, `InvestigationHorizonsTable.kt`, `SynthesisRepository.kt`, `InvestigationViewModel.kt`, `InvestigationDetailScreen.kt` | Streaming archives preserve **1,346 real Gaia rows** and **20,161 real JPL Horizons VECTORS rows** through the production archive core with integrity verification. Eleven standalone Kotlin tests passed. | Full data is exportable; if a cohort exceeds safe whole-cohort analytical memory it does not enter inference as an arbitrary prefix. Android Storage Access Framework, device UI and resumed in-progress upstream transfer not verified. |
| `PureTicCatalogRepository.kt`, `InternationalCatalogAudit.kt` | Removed unsupported CDS PHT table fallback; use the article's ExoFOP CTOI source. Ordered pagination retrieves **92 real VizieR Gaia rows** across the old cap; VSX and ASAS-SN controls and seven Kotlin tests passed. | SIMBAD/ESO live requests timed out. Page-budget exhaustion is marked partial; app still lacks a persisted provider continuation. Provider-specific IDs are not merged as independent detections. |
| `HunterSectorPlanner.kt`, `HunterSurveyRunner.kt` | Verified 94 supplemental official product scripts and both actual cadences for TIC 590241 in S109. Three Kotlin planner tests and two source-page parser controls passed. | Adaptive standard products only are eligible for the existing vetted plan. All fast products, nonchronological campaigns and unselected standard products are explicitly not evaluated. |
| `HunterResiduals.kt`, `TessFitsLightCurveEngine.kt` (diagnostic entry points; production unchanged) | Real known TOI‑4860 b: 46,565 ppm, independent S91 9/9, shifted phase control 0/10. After controlled removal of a central block, 1,974/3,292 held-out cadences remain and the real signal repeats 5/5, shifted control 0/6. A synthetic 75-ppm profile on real residual noise was not recovered. | Neither one positive nor one missing-block control validates a looser threshold. Still open: working sub-0.6-day validation, shallow/deep reliability across populations, treatment of residual selection and overlaps below 65%, circumbinary templates and independent negative controls. |

The focused tests do not attest the full Android API 30–36 matrix, complete
visual matrix or release signing. Register entries not addressed by these
specific changes stay open or partial. No local FAP was enabled and there is
no claim of discovery or complete TESS coverage.

Evidence: [TOI intervals](../final_release/TESS_TOI_SURVEY_PAGING.md),
[Gaia/Horizons](../catalog_limits/GAIA_HORIZONS_DISK.md),
[NASA staging](../catalog_limits/NASA_POPULATION_MEMORY.md),
[International](../international_paging/README.md),
[TESS cadences](../planet_hunter/CADENCE_SUPPLEMENT.md),
[Hunter eligibility](../planet_hunter/EXPANDED_ELIGIBILITY_REPLAY.md).
