# Native Hunter review experiment

Parent c417b2ed61daa16ae786174da54049e04dae1281. This change moves an existing
research band into resumable native review and tests more alternatives. It
does not change automatic eligibility, promotion, notifications, or masking.

## Replay

From repository root with Kotlin/JVM, curl and Python 3, using a fresh OUT directory:

    python3 repair_audit/planet_hunter/replay-review-coverage.py OUT --ultra
    python3 repair_audit/planet_hunter/check-adaptive-review.py OUT

All 14 SPOC 120 s PDCSAP products are pinned by MAST URL and SHA-256 in
ultra-products.tsv, review-coverage-products.tsv and short-review-products.tsv.
The replay verifies TIC, sector, cadence, quality filtering, uncertainties
and chronological separation. It runs the extracted Kotlin numerical code,
not WorkManager. Period and phase come from A. Only B span enters the window
bound. No fitting to B flux. These are selected known systems from previous
experiments. Neither target selection nor the new band is blind to their class.

## What changed

Native NO_RECORDED_EVENTS and KNOWN_HOST_RESIDUALS now schedule both review
bands on every reached pass. The standard branch still determines whether
there is a next pass. Search 0.20–0.35 d with a log step no greater than
log1p(0.005 / T_A), alongside the unchanged 0.35–0.60 d and standard spectra.
T_A is elapsed discovery time in days. The envelope is an engineering choice,
not a bound derived from every transit shape. Independent files prevent the
bands from overwriting one another. The v3 campaign cursor does not inherit
completed v2 coverage. Earlier history is retained. Masks come only from the
existing standard logic. No band provides FAP.

| Target | Sectors | Former standard / short peaks (d) | Added peak (d) | Offset from reference | Independent B |
|---|---|---|---|---|---|
| GJ 367 b | 35/36 | 6.74672 / 0.48296 | 0.32195490 | 2.79 s | 6/69, one control hit |
| TOI-6324 b | 77/78 | 1.39612 / 0.55834 | 0.27924570 | 2.13 s | 2/64, no control hits |

References for comparison after fitting are [GJ 367](https://exoplanetarchive.ipac.caltech.edu/overview/GJ%20367)
and [TOI-6324](https://arxiv.org/abs/2502.16087), using the periods recorded
in GJ367_BLIND_DIAGNOSTIC.md and SUB035_AND_SECTOR_DISCOVERY.md. Differences
are descriptive, not uncertainty estimates. Native fits here use the current
engine and differ from earlier standalone experiments. Both fail repetition.
These are additional period matches in A, not two detections in A and B.

## Fallback refits

Keep the three greedy A picks. One additional spectrum traversal finds the
strongest still-eligible cell per frequency interval of width 1/T_A. Sort
by power then grid index. Reject neighbours within 1/T_A of any retained
frequency. Memory scales with occupied frequency intervals. Close neighbours
and second-best cells can be missed. The file checkpoint reuses completed
ranks only for an identical ordered roster. Legacy index mode stays unchanged.

In adaptive-results.tsv the four pairs yield 54, 24, 24 and 21 alternatives
versus three each. All original picks and dominant statistics agree. Of 111
additional fixed predictions, 84 had control hits, 15 were partial and 12
were not recovered. None passed. One pre-existing binary alternative still
passes the repeat test, so this test alone is insufficient. The panel forces
the diagnostic comparison for every pair, while the app uses fallback only
on eligible paths. See ultra-results.tsv for the two short-period cases.

A second JVM run reproduced the files exactly. The four-pair adaptive replay
took 14.55 s and the historical replay 5.51 s under concurrent build load
with -Xmx600m. The adaptive harness also recomputes the original grid.
Maximum child RSS across the two runs was 311072 KiB. These are harness
measurements, not a phone benchmark or isolated algorithm speed ratio.

Local false-alarm calibration remains unavailable. Neither positive hosts
nor the active-star and binary challenges form independent adjudicated nulls.
A future calibration must include the complete selection and repeated search
on independent targets. No transfer from [SPOC](https://heasarc.gsfc.nasa.gov/docs/tess/data-handling.html).
No claim for additional planets, general completeness, joint overlapping
transits, native 20 s ingestion, FFI production coverage or on-device validation.
