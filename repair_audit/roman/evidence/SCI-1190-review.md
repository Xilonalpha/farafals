# Roman bounded review at ccc4e2f
Source: [STScI CGI Science Data Products in MAST](https://outerspace.stsci.edu/spaces/Roman/pages/473858412/CGI%2BScience%2BData%2BProducts%2Bin%2BMAST). Neither the CGI data nor these tests establish survey coverage, detections, PSF subtraction, contrast, or accurate exposure-midpoint timing.

| IDs | Reconciliation |
|---|---|
| 473, 1030 | Scope unchanged: a single digest-pinned public CGI commissioning FITS and a single program-1008 WFI commissioning segmentation-map ASDF respectively. Not arbitrary CGI/WFI products. |
| 474, 1183–1184 | Actual `RomanCgiDownload.load` uses `loadFile`, bounded network chunks and seekable disk source; raw FITS is not held as one payload array in production. Decoder retains the full selected *preview* raster as doubles (1,048,576 × 8 bytes); 16 MiB source / 2048 axis / 1,048,576 sample limits still apply. Host replay sampled 141,636 KiB whole JVM RSS, including a deliberate copied raster in the negative test; not Android heap or peak production consumption. |
| 475 | No fast network cancellation demonstrated. `HttpsURLConnection` has 12/20 s connect/read timeouts and disconnects in finally; host offline/retry negative here is cached-file corruption, not deliberate link interruption. Open. |
| 1020–1021 | Registry places these under OfficialNeoFeeds.kt, not Roman. No position claimed. |
| 1022, 1025 | `RomanWfiArchive.parse` validates echoed paging/program and per-row WFI/file identifiers; contract still explicitly metadata only. |
| 1023 | `RomanWfiArchive.parse` rejects duplicate IDs within each page and advances by returned count. No pinned cross-page snapshot or whole-population identity guarantee shown. |
| 1024 | Metadata WFI transport has bounded OkHttp call timeout and between-read coroutine checkpoints; waiting call/read is still synchronous with no verified immediate cancel. Open. |
| 1026–1029 | WFI product source retains size, ASDF magic and digest checks, conditional resume with expected ETag/range and full restart on 200, buffered disk and fd.sync/atomic move, URL sanitization. Source reconciliation, not a new WFI transport replay. |
| 1031–1033 | WFI product hash loop lacks cancellation cooperation; blocking transport unverified for immediate cancellation; different failures still share one sanitized message. Open. |
| 1171–1177, 1179–1181 | Stable Paczyński amplitude and constrained positive source/nonnegative blend, unique epochs, short-timescale triage only, positional fingerprint/checkpoint remain. Point-source rectilinear approximation, finite optimizer grid with no global guarantee, and physical power-loss durability remain limits. |
| 1178 | Extreme inverse variance remains open; no change to photometric weights or scientific thresholds. |
| 1182 | Existing `RomanPointLens` checkpoint compares restored best against `evaluate` at its stored parameters before reuse, not structure-only. Dedicated regression mutates source coefficient with valid record digest. This does not independently prove optimality of the best among skipped trials. |
| 1185–1188 | Generic preview still has structural bounds, BLANK/non-finite → NaN, no exact 64-bit integer guarantee above 2^53 in Double, and no universal trailing-HDU audit; separate all-five-HDU validation only for pinned L2b. |
| 1189–1190 | Pinned L2b auxiliary audit now validates its original unnamed SCI image HDU structure as well as ERR/DQ/BIAS and compares every sample bitwise (canonical missing values) to SCI decoded directly from the pinned source. A preview with a forged raster and genuine SHA field is rejected. No universal DQ or calibration claim. |

## Replay evidence
Fetched 10,725,120 bytes from the official MAST pinned product source; SHA-256 `4c53a81513f93b123277c70a99edb919e8fd8222345770429af9f46f95e9eb78`. Three repository JUnit CGI tests passed with exact production Kotlin. `RomanCgiReplayKt CGI.fits` loads through the disk cache, and verified 1,047,395 finite SCI, 1,048,576 positive finite ERR, no SCI/DQ finiteness disagreements, DQ {0:1047395,34:20,130:1000,162:161}, 1,024 finite BIAS, rejection of forged preview pixels, offline cache equality, and corrupt cache rejection. No Android execution.
