# Public observational-frame extension: native TESS sectors 105–108

The earlier public native index audit stopped after S101–104 timed out, so the four official S105–108 index endpoints had not been requested. The [official MAST bulk page](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html) lists these distinct native light-curve scripts. Following recent successful retrieval of the distinct S18/S58 public target-pixel index files, we obtained just the previously unrequested S105–108 scripts as text (never executed). Four HTTP 200 responses, exact content lengths and SHA-256 verified, 9,808,276 bytes total, 10.588 seconds summed transfer wall times. No S101–104 retry, no S3 listing, no FITS data or target-specific queries. Each original index is retained locally, with per-response receipts.

Strict filename and matching URI parsing admitted 49,788 new native 120-second TIC-sector rows: 12,996, 12,996, 12,998, 10,798 respectively. All match exactly the existing pinned planned target-list detector metadata. Fourteen planned entries have no native product in these new snapshots, not evidence that the stars lack transits. Zero duplicate rows or ambiguous revision identities in the union. Original 100 native index shards were hash-pinned and reused, not downloaded or modified.

Reusing the exact public matching algorithm and independent SciPy maximum bipartite matching:
- 1,693,869 unique native target-sector rows across 104 sectors; 1,693,868 join planned rows, one unmatched legacy row remains.
- Early/late public common TIC count rises from 111,890 to 116,160.
- Distinct detector-pair edges rise from 18,482 to 19,090.
- Maximum detector-disjoint geometry grows from 701 to **753**, with exact minimum vertex cover and independent SciPy cardinality both 753; the distinct-TIC assignment attains all 753. This is +52 possible geometric pairs, not +52 certified nulls.
- Both full local aggregate executions produce identical output.

This is an extension of the *public observational frame*, not a selected or released scientific control cohort. Geometry does not establish astrophysical identity separation, contamination, independence of terminal scores, control-null truth, actual product bytes, or coverage. No protected roster or observation access, no private individual identity transmitted, no changes to any protected or production branch. Certified independent null count remains zero. FAP/FPP/NFPP and matched-FAR superiority remain unestablished. Do not treat detector geometry capacity as a statistical sample size.

Reproduce with prior public-precision-frame native-index-raw resources and raw planned target lists, original pinned S105–108 text files, ACQUISITION.json and audit.py; no source scripts are executed. This research branch retains aggregate evidence and reproducibility code only.
