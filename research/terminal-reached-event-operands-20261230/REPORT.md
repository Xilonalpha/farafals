# Exact event-wise fixed-clock gate reconstruction and loss decomposition

On the exact actual Kotlin worker capture (GitHub run 52846231023 on commit 61f0eba49dafdd5d1233cc97c06784c7a8891cc9), the original four public FITS products and verified preprocessing were reused. The existing native and alternate A seals and B-series identities were independently bound; no ephemeris was refit on B. The source of the event algorithm is TessFitsLightCurveEngine.kt blob 43eb0af55c906f971b8fb54661d3759a6c3fb89a, phase controls TransitShape.kt blob 66d64b3ab22acefd0e04637842d07f94f70cea69, and serialization HunterAlternativeCheckpoint.kt blob da17d18d9539109e5e0ff92f61175e03a1de8a68. The actual Kotlin gate uses an outside median and MAD, clipped lag-one correlation with gap exclusion, two cadence hits and a summed deficit condition using its existing variance inflation. These are screening operands, not a significance or probability.

All 407 finite/reached phase SHA-256 digests are byte-for-byte reconstructed from 9,747 actual event operand records, including 27 singleton events. Five phase receipts have no gate operands and remain explicitly unavailable. Replayed counts, minimum and maximum conditional ratios match the actual captured results, with no reinterpretation of empty as zero.

## What actually fails in B

| Reached sealed rank events | Primary | Controls |
|--|--:|--:|
| Covered (>=2 original gate rows) | 2,130 | 6,404 |
| Supported | 296 | 215 |
| Hits condition fails only | 4 | 9 |
| Summed deficit condition fails only | 409 | 1,362 |
| Both conditions fail | 1,421 | 4,818 |

The 92 sealed B-rank boxes have 61 control alerts, of which 16 have exactly one supported off-phase event, 4 uncovered control statuses, 7 not recovered, 2 one-event, 14 partial, and 4 repeated. The primary suppression is primarily insufficient summed deficit or failure of both requirements, rather than solely the two-cadence hit requirement. A single supported off-phase event suffices to trigger an alert in the unchanged existing gate. These counts quantify the bottleneck in these two previously used development fixtures; they are not independent counts of planets or controls, not evidence that any veto should be removed, and not an independent sensitivity measurement.

Eleven additional direct A/B routes are separately summarized and exact-reconstructed; no double counting of their repeated receipts. All results are diagnostic, with the original decisions unchanged. The whole-family terminal statistic remains unresolved, FAP/FPP/NFPP unavailable. No new provider requests, no protected data, no production or APK changes, and no new acceptance thresholds.

The existing artifacts are referenced rather than duplicated. The code reuses the already verified public FITS parser (source-restore/audit_raw.py) and prior receipt binding (research-capture/verify_b_actual.py) as in the previous source-custody audits.
