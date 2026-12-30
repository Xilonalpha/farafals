# Complete DR25 supplemental versus automated Kepler event adjudication

After the public MAST legacy false-positive file proved to be a 2012
snapshot without explicit FPWG certification, use the official NASA
[DR25 supplemental activity table](https://exoplanetarchive.ipac.caltech.edu/docs/PurposeOfKOITable.html),
whose documentation describes best-knowledge classifications using a mix
of automated/orphan vetting and human FPWG adjudication when available.
It is not the uniform automated sample, a complete per-row FPWG
certification record, or evidence that a star has no planet. In particular,
NASA's delivery documentation notes seven then-confirmed planet labels
were disputed by FPWG. Do not equate catalogue disposition with truth.

Two untargeted full-table TAP retrievals: supplemental HTTP200 714,680
bytes, 9,564 rows; automated HTTP200 599,633 bytes, 8,054 rows. The exact
supplemental mission dispositions match the published 4,717 candidates
and 4,847 false positives. Validate all exact KOI/KIC identities; all
8,054 automated rows join to supplemental, zero KIC conflicts; 1,510
supplemental-only events (615 candidates, 895 false positives).

| Automated mission label | Supplemental candidate | Supplemental false positive |
|---|---:|---:|
| Candidate | 3,900 | 134 |
| False positive | 202 | 3,818 |

336/8,054 labels change; this is a **catalogue reconciliation**, not a
measured error rate or proof of manual adjudication for every changed row.
The archive's separate disposition field disagrees with mission label for
9 supplemental mission false positives labeled confirmed by the archive,
and one mission candidate labeled archive false positive. This current
snapshot is not necessarily identical to the original seven cases in the
delivery documentation. No individual identity list published.

All 599 events in the historical MAST file match exact KOI/KIC in the
supplemental table (legacy float encoding verified to within 0.002 centi-KOI;
no approximate astronomical identity matching). 572 have mission FP,
27 mission candidate; archive disposition 567 FP, 21 candidate, 11
confirmed. 567 have a match in automated DR25 and 32 are supplemental-only.
Of the 567, 25 automated candidate→supplement FP and 15 FP→candidate.
Therefore the old file cannot be treated as an immutable truth set.

Actual supplemental flags: of 4,847 mission FP, 1,529 not-transit-like,
2,216 significant-secondary, 1,889 centroid-offset, 1,148 ephemeris-match;
1,534 multiple flags, 94 no major flag. These flags overlap and are
observational disqualifiers, not certified mutually exclusive causes.
One mission candidate has `koi_fpflag_nt=465`, contrary to documented
binary semantics; initial strict audit rejected it, and revised audit
preserves invalid value/row separately, never maps it to true/false.
11 other mission candidates have at least one valid major flag. SQLite
independently reproduces both exact label transitions and all joins;
two complete Python executions identical. No protected files, individual
identities, new light curves, or targeted external requests. This offers
more defensible Kepler-specific event challenge labeling, but cannot
calibrate a host-level TESS null or substitute for FPP/NFPP scenario truth.
FAP/FPP/NFPP remain null; production and thresholds unchanged.
