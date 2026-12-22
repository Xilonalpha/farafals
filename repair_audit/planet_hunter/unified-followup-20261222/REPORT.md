# Unified engine follow-up — source continuity and short-period scope
22 December 2026; base a73431ae04ef61ee4b253703bbd196587c090a50. The 2a3dc7a technical candidate is conserved. No new promotion criteria, signatures, publications or calibrated probability.

## One confirmed operational defect and a bounded correction

On exact base [Hunter real FITS Android run 51058889232](https://github.com/Xilonalpha/farafals/actions/runs/51058889232), API 30 and 35 succeeded, API 36 job 157649731499 failed. Its log shows repeated IOException/EOFException on INDEX_A at zero bytes, no HTTP status, pauses and automatic retries for six minutes. This is **an incomplete real-network acceptance test**, not evidence of a FITS parser failure. Its specific failed job was retried without modifying tests or trust. The underlying cause of emulator IO interruption is not proven.

The official STScI archive handbook and archived newsletter identify archive.stsci.edu and stdatu.stsci.edu as names of the archive: [MAST handbook](https://archive.stsci.edu/manuals/archive_handbook/chap1.html), [MAST newsletter](https://archive.stsci.edu/files/live/sites/mast/files/home/news/archived-newsletters/_documents/1998-11.pdf). In a fresh TLS-verified cloud download, archive.stsci.edu returned HTTP 503 for sector 97, but stdatu.stsci.edu returned 200, 2,561,010 bytes and exactly the previously archived SHA-256. Both hosts returned 200 for sector 98 in the final requests and delivered identical 2,559,434 bytes and the historical SHA-256. Actual response headers are retained with normalized line endings and trailing whitespace; the byte hashes of original header dumps are recorded separately. No status is omitted. The alternate host returned 503 for sector 1 and for the EB CSV in this check; neither endpoint is universally available, and we did not add an unverified EB alternative.

| Sector | Verified parsed unique TIC products | SHA-256 |
|---|---:|---|
| 97 | 13,000 | 5302154092858f40f99833f3c2af5d161e956649787fc24db3007b87e1dd7344 |
| 98 | 12,992 | cf74aecffe43df81b9c4ac7dab1ec70be65ff24741c8f66910987ef0c427c1b9 |

The actual worker keeps the existing primary and its bounded retries. Only after eligible exhausted transport errors (including the observed EOF) or selected transient 5xx without Retry-After does it try the fixed exact STScI alias for that same index. TLS/hostname verification, no redirects, URL-keyed independent partial files, content-length, Range, ETag and SHA validation remain unchanged. No fallback on certificate, storage, integrity, HTTP 404, 429, Retry-After, cancellation or arbitrary path. It cannot combine a prefix from one origin with a response from the other. The actual downloaded body must still pass the original sector parser and hash checks; an unavailable endpoint is not an empty catalogue. Current root-trust configuration unchanged; older API alias connectivity is not claimed.

The versioned index cache atomically stores exact URL and device retrieval time, its metadata hash, and original body SHA; reads legacy envelopes without inventing their source. Worker run summary, per-target outcome and saved candidate/mono evidence preserve seed index receipts with LIVE/CACHE and exact URL when known. Same body hash preserves cursor identity even if the validated transport origin changes. Existing MAST Batch path now uses the same streaming parsed cache instead of a redundant 10 MiB materialization and cap. The two exact real alias downloads parsed and reopened; the test injects the primary 503 and uses those actual separately fetched bytes, not a claim of full Android live recovery. New protocol tests include deliberate primary prefix interruption, four total same-origin attempts (initial plus three retries), fresh complete alias transfer, TLS/rate/integrity refusal, error propagation, cache URL tampering, and old-cache compatibility. Existing transport tests preserved: 21/21 scoped host tests passed in 21.406 s. Full Android CI remains to run on the new commit.

## New predeclared short-period experiment

The A-only original Astropy C likelihood refit had previously been compared on the standard band, leaving an unresolved question about its benefit below 0.6 d. Before reacquiring flux, we froze a regression panel of six known short/ultrashort planets and two known EB controls, using already recorded SHA-256 and exact sector pairs from prior reviews. See [protocol](PROTOCOL.md), [panel](panel.tsv). These are not new independent hosts. No catalogue periods used by the search. Actual worker native grouped-trend A and independent B, all 16 verified FITS, 246,423 accepted native cadences, eight complete Kotlin short/ultra grids with 14,325 trials. Astropy refits the same 12 A-ranked periods per host, 96/96; a separate LHS native exact-trend CI comparison adds 12 fits and a repeated population (108/108 total, not extra independent subjects). All B flux remains fixed evaluation only, no B-based selection or retiming.

| Host | Kotlin A maximum fixed B | Astropy A-likelihood maximum fixed B |
|---|---|---|
| LHS 3844 b | 45/46 partial, 0 controls | 44/46 partial, 0 controls |
| GJ 367 b | 7/69, 2 controls | 7/69, 2 controls |
| TOI-6324 b | 2/64 partial | 3/64 partial |
| TOI-2260 b | 0/45 | 1/43, 1 control |
| TOI-1442 b | 0/56 | 0/56 |
| TOI-1444 b | 0/36 | 0/36 |
| EB 355635441 | 0/67, morphology warnings | 0/67, morphology warnings |
| EB 284461108 | 8/54, A morphology warning | 8/54, A morphology warning |

Both methods recovered the published period to 1% in 5/6 known planets, **zero** passed the existing independent repeat gate. Across all native ranks, 0/96 repeat; no extra detection justified by increasing channels below 0.6d. The separate LHS CI exact-trend regression reproduced 45/46 vs 44/46; the strict test is unchanged. Individual B event at cycle 88, BTJD 4142.189066990721: 15 cadences span -14.010 to +13.991 minutes (predicted half-duration 14.322 minutes), i.e. genuinely sampled, not an uncovered gap. Existing correlation-inflated sum contrast 4.28264 (uncalibrated); only **one** cadence exceeded its individual drop criterion, not the required two. This isolates the exact rejection cause in the current production estimator. It would be inappropriate to drop that predicate post hoc for this case: prior cumulative support diagnostics also recover EBs and independent calibration has not established a safe replacement. Trace instrumentation only, numerical predicate unchanged. No improvement or independent final validation asserted.

References: [Astropy BLS algorithm](https://docs.astropy.org/en/stable/timeseries/bls.html), [official TESS product definitions](https://heasarc.gsfc.nasa.gov/docs/tess/data_products.html), [TESS pipeline validation](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html). Reproduce with the pinned original archives and the exact code via reproduce.sh. Local JVM and JNI only, no Android timing or calibrated sensitivity. Scientific acceptance (FAP, completeness, false promotion) remains NOT MET. No further widening of this unsuccessful short-band reference arm.
