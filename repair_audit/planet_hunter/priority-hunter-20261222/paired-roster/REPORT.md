# A/B seed-roster coverage, independent metadata review

Base: e2adbfd6d403eaa157f52d3b31422f68296bc08e. The previous runner required a TIC in **every** selected seed index. A two-group periodic search only needs nonempty, chronologically disjoint discovery and validation product groups. The new roster intersects the union of each configured group when the selected periodic pair contains multiple seed sectors. It preserves all old strict-intersection source records, uses a new policy-scoped cursor and source digest, and records the actual selected filenames. Legacy single-pair, mono union and MAST Batch scopes are unchanged. There are no changes to transit, repeat, morphology, EB or FAP criteria; a target is not a detection.

Run `python3 repair_audit/planet_hunter/paired-roster-20261222/replay-metadata.py .` to enumerate the bundled 120 s SPOC metadata. METADATA.log gives exact source and extra-cohort digests, sector counts and six targets selected by a frozen SHA ranking before any photometric or catalog inspection. These counts are potential target coverage **before** EB exclusion, catalog filtering and valid photometry, not observed performance or completeness of the live archive:

| Configured A → B | Every seed | ≥1 product per group | Additional |
|---|---:|---:|---:|
| 3+4 → 5+30 | 2,429 | 15,403 | 12,974 |
| 9+10 → 11+12 | 5,289 | 11,278 | 5,989 |

A deliberately simple independent set enumeration verified the metadata counts, not the Android execution. An actual production Kotlin compile of HunterSurveyCoverage and its test passed all three JUnit tests, including the unequal-group and one-sided rejection controls (JUNIT.log). Full runner/Android build should still run in CI.

## Real product and novelty control

The first frozen extra target in SOUTH_9_12, TIC 403912748, is absent from two configured seed indexes. Both extant products were read directly in full through [official MAST](https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2Ftess2019085135100-s0010-0000000403912748-0140-s_lc.fits) on 2026-12-22 using default verified HTTPS, and streamed to SHA-256 without writing an archive. Declared and received byte lengths matched, complete 2880-byte blocks, and the primary header declared NASA/Ames, telescope TESS, TIC 403912748 and the respective sector. This is not a FITS parser/quality/photometric result.

| A/B | File | Bytes | SHA-256 |
|---|---|---:|---|
| A S10 | tess2019085135100-s0010-0000000403912748-0140-s_lc.fits | 1920960 | 8250b4c210e3af004d22977949f4abc762f41557f3303957d4d1467d9c311c37 |
| B S11 | tess2019112060037-s0011-0000000403912748-0143-s_lc.fits | 1984320 | 9ad8c9981782150865d1a6a9bd5b4630304c82cae6cc353fd0d00fc629278811 |

The exact selected TIC is a **known TCE host**, not evidence of an original planet. Two official NASA TAP scoped counts (`SELECT COUNT(*) AS rows_count FROM toi WHERE tid=403912748`, and the corresponding `pscomppars` exact TIC predicate) both returned HTTP200, `[{"rows_count":0}]` with the same original 22-byte body digest 1c9b6083f7e96c9f7aa411b7c9b9f20f339cf18c0c0ccc23f27165e341012ddc. The [Exo.MAST TCE list](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/403912748/tces/) instead returned three event identifiers, `s0001-s0013:TCE_1`, `s0001-s0013:TCE_2`, `s0001-s0013:TCE_3` (HTTP200, 69 bytes, SHA-256 3183e3dd5c9fd16de03f07a47eb3888e2f6090ddccfb6ee5a7fcd55795b9dcac). The [CTOI pipe endpoint](https://exofop.ipac.caltech.edu/tess/download_ctoi.php?ctoi=403912748&output=pipe) returned a one-line header beginning TIC ID|CTOI|Promoted to TOI (HTTP200, 1259 bytes, SHA-256 27560dfe85cc3ed65173029ac0ab3564012ae4eb19752cfff8359b7b363d971d); no attempt to interpret contributor fields. Header-only was not run through the production parser here. Positive TCE membership alone correctly means the NO_RECORDED_EVENTS campaign should not treat this host as eligible. The more general blind INDEX_ROSTER campaign may still search its independent photometry for further signals; this is not a detection or a FAP estimate.

No whole-population completeness, independent light-curve sensitivity, number of new planets, or astrophysical confirmation is inferred. Do not select only the successful downloaded pair after looking at detections; the frozen roster defines six ordered controls, of which only one pair was actually downloaded in this scoped review.
