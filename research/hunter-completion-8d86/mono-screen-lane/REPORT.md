# Native single-dip lane: exact public development replay

The periodic worker explicitly marks `MONO_SCREEN` as not applicable. The single-dip campaign is a different policy: it calls the same photometry path with native sampling **and without the periodic grouped trend**. Reusing the prepared periodic arrays, especially the legacy grouped case, would not reconstruct this lane. The original source at 295737a2 has SHA-256 `53b26fec27528a20370b86dc8141771f5e0aeec217c3792c4473f1f1af9f0f3b`; its Git blob `7403bc6cae8852bc49d16bf1916efda4d65c45be` also matches the parent research HEAD. No detector, threshold, or production source was changed.

The plan was frozen before calculation, using all six existing public regression FITS receipts (three hosts, two products each). All six original product digests and raw-cadence counts were reproduced by the already verified FITS parser. The actual original Kotlin native detrending function and exact multiset implementation, plus the original mono screen function, were extracted without editing their bodies. Independent Python uses explicitly indexed local medians and a vectorized run-boundary calculation, not Kotlin's tree or grouping implementation. All 140,983 original accepted native cadences survived the exact native trend. All 704,915 fields (time, raw flux, detrended flux, normalized error, raw error) were equal; all six report callbacks agreed. Repeating the Kotlin execution and independent check returned byte-identical result and normalized files.

| Public development host | Sector | Native rows | Qualified contiguous groups | Original screen outcome |
|---|---:|---:|---:|---|
| 15363900 | 10 | 14,833 | 0 | ZERO_QUALIFYING_GROUPS |
| 15363900 | 11 | 11,700 | 0 | ZERO_QUALIFYING_GROUPS |
| 231717326 | 97 | 29,426 | 26 | MULTIPLE_QUALIFYING_GROUPS |
| 231717326 | 98 | 25,802 | 29 | MULTIPLE_QUALIFYING_GROUPS |
| 259377017 | 97 | 30,304 | 11 | MULTIPLE_QUALIFYING_GROUPS |
| 259377017 | 98 | 28,918 | 3 | MULTIPLE_QUALIFYING_GROUPS |

69 qualifying runs, 139,831 adjacent-triple opportunities, and 1,395 threshold-crossing triples. The largest triple-minimum standardized drop varied from 1.77 to 8.62. Crucially, a maximum above three is only evidence that at least one group exists, **not** a mono-screen acceptance: four strong/multiple-group products are unresolved, not isolated single transits. The full terminal family must retain this nonmonotone uniqueness condition and the bracket/duration gate; triple opportunities overlap and cannot be treated as independent tests. None of these six products returned a single dip; no sensitivity estimate for isolated dips or authenticity claim follows.

`PLAN.json`, `INPUTS.json`, `KOTLIN.json`, `RESULT.json` bind the frozen scope, original inputs, computation and independent comparison. The raw original FITS and derived binary rows are already locally conserved; no redundant archive or photometry is published. `prepare.py` requires the existing original public custody directories and pinned source, not a protected population. Compile the extracted original source and RunMono.kt with the existing Kotlin 2.0.21/compiler classpath and org.json; run the JVM entry point, then verify.py. No full Android mono worker campaign was executed; positives/bracket rejection have not been independently measured on this six-product set. No calibrated terminal score, FAP/FPP/NFPP, same-FAR advantage or new discovery is asserted. Protected data remain unopened.
