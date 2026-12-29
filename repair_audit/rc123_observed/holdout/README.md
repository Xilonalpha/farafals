> **Correction, 18 December 2026.** The original block-sign controls described below are excluded from scientific use. Residuals were already centred on zero. See the [replacement audit](../../residual_replay/README.md). Historical counts below document prior output only.

# Second TESS sample, 2026-12-18

Selection frozen before the two period searches. NASA Exoplanet Archive TAP queries

    select top 120 pl_name,tic_id,pl_orbper,pl_trandur,pl_trandep from pscomppars where tran_flag=1 and pl_orbper between 0.6 and 5 and pl_trandep between 0.1 and 1 and tic_id is not null and pl_trandur>0 and sy_tmag is not null order by sy_tmag asc,pl_name asc
    select top 120 toi,tid,pl_orbper,tfopwg_disp from toi where tfopwg_disp='FP' and pl_orbper between 0.6 and 5 order by toi

First 60 unique TICs per query with SPOC index matches, using the first matching product. Excluded the initial 59 TICs and local lot 123 sweep TICs. Same filters, checksums and search algorithms as the parent directory. No injection or simulation. No claim of independence from all historical development data.

Run the parent extraction and Kotlin compilation, then from a clean copy of this directory run

    python3 ../reference.py targets.json > observed.jsonl
    kotlin -cp /path/to/bench.jar BenchKt *.fits > kotlin.txt
    python3 analyze.py

60 confirmed planet hosts and 60 TOI FP targets yielded 120 matching accepted row counts. The Kotlin period agreed within 1% for 57/60 positives. Of 60 catalog false positives, 48 showed a significant periodic signal and 44 matched the published period within 1%. A true periodic dip can be an astrophysical false positive. This measures BLS response before catalog, centroid and other vetting. It is not a noise-only FAP, a survey-wide specificity estimate or a test of the final candidate classification. The Wilson intervals are descriptive for these selected cases. FP is the disposition of a particular event, not of all signals at that TIC.

## Manifest integrity and interpretation

The stored 120 observation records and 120 Kotlin output products were cross-checked: all TICs and product filenames are unique and the manifests match. All 120 records were readable in the stored results. Significant periodic signals occurred in 58/60 confirmed-host observations and 48/60 FP-event observations; period agreement within 1% was 57/60 and 44/60 respectively. The denominator is all selected targets, not only successful reads. This is a reanalysis of stored outputs, not a fresh FITS download or independent execution of the detector.

A noise-only false alarm calibration requires a separately frozen null experiment that preserves sampling, gaps and correlated noise, repeats the entire search (including residual passes), and reports uncertainty and the number of trials. Catalog FP events are not null light curves. No calibrated FAP or planetary probability is inferred from this sample.

## Inverted-flux diagnostic (not a calibrated FAP)

Regenerate and compile Bench.kt using the parent extract.py, then run on the same verified FITS products:

    kotlin -cp /path/to/bench.jar BenchKt --sign-control *.fits > sign-control.txt

This reflects detrended flux around unity while retaining timestamps and weights. It tests positive excursions with the same single-pass BLS search. It does not remove stellar variability, establish sign symmetry, generate independent null observations, or account for residual search passes. Keep this output separate from the original Kotlin results. No threshold adjustment or FAP estimate is authorized from this diagnostic alone. Execution completed; see paired diagnostic reconciliation below.

## Paired diagnostic reconciliation (2026-12-18)

GitHub Actions run 50270581235, commit ac3822789f4c6f9637907d0b9f91d0a9cbd5b227, verified all 120 frozen FITS hashes and executed the extracted production Kotlin search. SINGLE_EVENT_ONLY is a valid negative for the periodic detection endpoint, not missing data. All 120 pairs are classified. Confirmed hosts: both 5, original only 53, control only 0, neither 2; control 5/60 (Wilson 95% 3.61–18.07%). Catalog FP: both 6, original only 42, control only 3, neither 9; control 9/60 (8.10–26.11%). Combined 14/120 is descriptive only, not a calibrated FAP. No production thresholds changed.

A second diagnostic uses independently seeded per-product random signs on contiguous 12-hour time blocks after detrending, preserving timestamps and errors. It may preserve genuine signal fragments and alter correlations across block boundaries. One realization per product is not an independent null ensemble; do not infer a candidate-level FAP. The initial realization completed in run 50270947935; the expanded ten-realization results are documented below.

## Ten seeded block-sign realizations

Verified GitHub Actions run 50286003205: ten realizations on each of 120 hash-verified FITS products, all pairs valid. Confirmed-host group: 0/600 significant controls; catalog-FP group: 1/600. Combined descriptive count: 1/1200 (0.08333%). Nine realizations had zero detections, one had one. Global inversion separately yielded 14/120. Repeated controls on the same observations are dependent; block inversion can destroy correlated noise and real signals. These counts are not a calibrated candidate-level FAP and do not justify changing production thresholds.
