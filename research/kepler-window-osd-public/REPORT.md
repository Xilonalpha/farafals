# Complete DR25 TPS search-coverage and noise-context audit

The previous prospective frame was selected using four nominal MES threshold fields only. To establish how much the historical no-TCE observation actually constrains, the remaining ten threshold/CDPP fields, all fourteen timeout fields, timeout summary and two CDPP slopes were acquired in one **whole-public** NASA Exoplanet Archive TAP projection. The exact ordered roster matches all 200,038 distinct KIC IDs in the earlier pinned public DR25 stellar table. No individual target query, protected roster or photometry was accessed. The source schema and query are pinned in PLAN.json and TPS_SUPPLEMENT.sql. NASA's [DR25 stellar column documentation](https://exoplanetarchive.ipac.caltech.edu/docs/API_keplerstellar_columns.html) distinguishes nominal 7.1 MES, premature search termination, no attempted search and robust CDPP summaries. These are historical Kepler metrics, not local Hunter statistics.

The complete public [KeplerPORTs noisy-target list](https://github.com/nasa/KeplerPORTs/blob/master/DR25_DEModel_NoisyTargetList.txt), 8,629 distinct KICs with exact public Git blob and SHA-256, identifies targets not recommended for the published per-target Kepler detection-efficiency model (Burke & Catanzarite, KSCI-19111). It is not a binary list or a proof that a transit is false.

## Results

| Scope | Hosts | All 14 nominal MES, all timeouts zero, positive CDPP | Previously four nominal but not all 14 complete | Published noisy-model flag | Complete and no published noisy flag |
|---|---:|---:|---:|---:|---:|
| Entire public DR25 stellar table | 200,038 | 178,899 | 9,141 | 8,629 | 175,582 |
| External frozen survivors | 1,189 | 1,125 | 64 | 36 | 1,103 |
| Pre-frozen DR2 aliases | 809 | 751 | 58 | 28 | 736 |

For the 1,189, all 64 incomplete hosts have at least one raised MES threshold and at least one timeout=1; positive CDPP values exist for all durations. Of the 36 noisy-model flags, 22 occur among the 1,125 fully completed searches. Among the 809, 15 of 28 noisy flags occur in the 751 completed searches. There are 120 and 95 positive long-duration CDPP slopes in the two cohort scopes respectively. Published summary flags match the conjunction of all nominal MES and all timeout zero across the 200,038 rows where the summary is defined. The stored long-timescale slope was independently recomputed using six longest-duration CDPP points; cohort median absolute difference 3.05e-6 (max 1.47e-4); rounding/model implementation differences not reinterpreted as a new threshold. An independent pandas/NumPy vectorized verification agrees on 357 aggregate/per-duration counts and the complete/noisiness intersections. All category counts are descriptive only; no target is excluded or certified from these flags.

## Actual data-product limitation

NASA lists 397,418 individual window and one-sigma depth FITS files (~670 GB) in its [bulk-download directory](https://exoplanetarchive.ipac.caltech.edu/bulk_data_download/), not practical to acquire as a complete new local collection. The published SysSim compressed [window-function package](https://github.com/ExoJulia/SysSimData) exposes a valid LFS pointer but its actual media object returned 404; the two documented Penn State OSD files returned HTTP503. No repeat or targeted request was made. This audit therefore does not calculate phase-resolved search completeness or a true transit depth detection limit. It does not relax the frozen protocol or transfer Kepler's MES or detection efficiency to TESS Hunter. None of these 1,189 or 809 is certified as a true statistically independent null. No FAP, FPP or NFPP evaluated. Production and protected populations remain unchanged.
