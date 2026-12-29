# Resolve synthetic TCE association separately from undocumented flag semantics

Follow-up to the prior strict PLTI import. The existing pinned public injection tables were reused (no repeated retrieval or new original photometry). The additional data are the three official [DR25 simulated Robovetter Results](https://exoplanetarchive.ipac.caltech.edu/docs/KeplerSimulated.html) metadata tables (`kplr_dr25_inj{1,2,3}_tces.txt`), one bounded public request each. Raw SHA-256 and sizes are in `tce_membership.py`. All equality comparisons are on anonymous exact simulated TCE identity within the designated source group; no target identities, protected rosters or photometry in output. The original classification of code 2 as undocumented is preserved; we explicitly distinguish verified catalogue association from proving the exact flag's intended definition.

## Measured facts on all 199,984 injected-event rows

- Flag 0: all 123,112 rows have no valid TCE identifier or positive measured MES/recovered period in the retained table.
- Flag 1: all 71,384 rows carry a distinct valid simulated TCE identifier in their designated group. All have positive measured MES and period. The nearest of the officially mentioned period ratios {1/3,1/2,1,2,3} is 1 for every row. This is a geometric diagnostic, not a new equivalence tolerance.
- Flag 2: all **5,488** rows have a valid TCE identifier, positive measured MES and positive recovered period. Nearest documented ratio is nonunit in **5,474/5,488**; 14 are nearest 1. In INJ1 the nonunit rows are 109 half, 9 third, 415 double, 49 triple; INJ2 68 half,7 third,202 double,31 triple; INJ3 4,482 half,6 third,90 double,6 triple. No new period or epoch matching criterion was applied. A closest ratio need not be a physically correct harmonic.
- Exact repeated simulated TCE identifier occurs in **2,096** INJ3 flag-2 groups, each paired injected event rows, no reused TCE across flag 1/2 or between the three published catalogues. Thus the 5,488 flag-2 event rows map to **3,392 distinct simulated TCEs**.

## Complete catalogue cross-check

| Source | Distinct flag-1 TCEs | Distinct flag-2 TCEs | All unique simulated TCEs | Exact Robovetter catalogue match |
|---|---:|---:|---:|---:|
| INJ1 | 44,791 | 586 | 45,377 | 45,377 |
| INJ2 | 18,585 | 312 | 18,897 | 18,897 |
| INJ3 | 8,008 | 2,494 | 10,502 | 10,502 |
| Total | 71,384 | 3,392 | **74,776** | **74,776** |

Every catalogue identity matches the PLTI union and vice versa, no duplicates in the catalogue tables, zero cross-group shared TCE identifiers. This exactly reconciles the 74,776 *injected TCEs* count in [KSCI-19114-002, section 2.2](https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/kepler/_documents/KSCI-19114-002.pdf). The 76,872 event rows with flag 1 or 2 are not 76,872 distinct events/TCEs because INJ3 can have two injections linked to a single TCE. Flag-2 association and the harmonic-heavy pattern are verified; the official table still does not define the code as a binary exact-ephemeris success. For strict direct-period recovery we retain the documented flag-1 count; for **membership in the simulated TCE catalogue** we now have exact counts, not uncertain lower/upper bounds. No claim of independent planet recovery, null classification, or actual astronomical signal.

Simulated downstream Robovetter classifications (unique TCEs, NOT independent true planets): INJ1 PC 38,668 / 45,377; INJ2 PC 8,805 / 18,897; INJ3 PC 3,932 / 10,502. These labels remain model/pipeline dispositions on artificial signals. In particular a PC classification of a synthetic off-target or binary signal does not confirm a planet. An external pipeline's TCE associations and model dispositions cannot substitute for calibrated Hunter FAP/FPP/NFPP or sensitivity at equal FAR. The original protocol remains unchanged.

Reproduce `flag2.py` and `tce_membership.py` against the six public metadata files using pinned byte hashes. Both aggregate JSON results reproduced byte-identically. The raw tables remain local and are intentionally not committed; the three prior PLTI URLs and the three similarly named `kplr_dr25_inj{1,2,3}_tces.txt` links from the official page permit independent reproduction. No user-protected identities or outcomes accessed. No production modification.
