# Official TESS TPS search context for the complete frozen public two-era frame

The unchanged 6,406-source public frame (14,869 paired early/late visits, 20,154 distinct source-sector visits) is reconciled with all nine whole public SPOC TCE tables, S31–34 and S105–109. No target identifier was submitted to a provider, no protected identity registry or observation was accessed, and no filtered cohort was released.

All nine official TCE CSV files were retrieved exactly once and all 9,905 event identifiers are unique within their respective releases. The seven available single-sector release notes and the DRN128 supplemental table/PDF are also verified: 18 files, 31,178,014 original bytes. Seven pairs of independent published count declarations agree with their full CSV event and distinct-host counts and CDPP target counts; all TCE host IDs are in the corresponding whole CDPP table. Sector 32 has one malformed event-row sector string (s00G32), preserved and treated as unresolved for its host rather than silently corrected. This host does not intersect the evaluated public frame. The official index has no DRN for S108/S109 yet: their 848/1,016 listed TCEs are recorded, but the historical searched denominator is not claimed independently verified. Equal CDPP/DRN counts are not proof of exact historical input membership or raw-file equality.

| Original contextual stratum | Public hosts | Pairs | Hosts with at least one listed TCE on their stratum pairs | Pairs without listed TCE, both sectors count-reconciled | Hosts with such a pair |
|---|---:|---:|---:|---:|---:|
| Entire frame | 6,406 | 14,869 | 662 | 5,603 | 2,954 |
| 50 ppm | 25 | 52 | 1 | 14 | 8 |
| 80 ppm | 148 | 302 | 4 | 69 | 45 |
| 120 ppm | 547 | 1,221 | 26 | 386 | 208 |
| 300 ppm | 2,933 | 6,585 | 121 | 2,144 | 1,133 |
| 800 ppm | 4,502 | 10,064 | 309 | 3,622 | 1,925 |

All-frame paired statuses: 446 early-only, 254 late-only, 806 both, 13,363 neither listed. Counts refer to pairs, not independent stars. A TCE is an instrumental/statistical transit-like event hypothesis, not a confirmed planet or proof a target is unsuitable for a residual-signal injection. Conversely, no TCE is not a null certificate. The 25 frozen weak-precision sources remain unchanged; one now has an official TCE on a corresponding visit even though the earlier catalog-only check found no known astrophysical labels. This changes their adjudication evidence, not the selection. No false alarm or detection rate is inferred from these counts.

DRN128 documents only 8,476 targets, not a search of every public star across S1–92. The actual complete target-info table contains 2,437 TCE-positive hosts, matching the PDF, and none of the 6,406 public frame hosts. Its effective sector mask contains neither S31–34 nor S105–109. It cannot provide any joint-search evidence for this frame; it must not be used to deem its members historical no-TCE controls.

Python integer membership and independent SQLite join counts agree. Both full result reruns are byte-identical. Sources are the [official TESS TCE bulk directory](https://stdatu.stsci.edu/tess/bulk_downloads/bulk_downloads_tce.html) and [official release notes](https://archive.stsci.edu/tess/tess_drn.html), including [DRN128](https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_multisector_01_92_drn128_v01.pdf). Individual identities and original tables are not added to the research repository. The original acquisition receipts, public file hashes and parser are retained. The next step is physical contamination and independently adjudicated control eligibility, not another equivalent catalog sweep. FAP/FPP/NFPP remain unavailable; no changes to thresholds or production.
