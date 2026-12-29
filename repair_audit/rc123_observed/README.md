# Real TESS period recovery • 2026-12-18

NASA Exoplanet Archive TAP sync query

    select top 60 pl_name,tic_id,pl_orbper,pl_trandur,pl_trandep from pscomppars where tran_flag=1 and pl_orbper between 0.6 and 5 and pl_trandep>1 and tic_id is not null and pl_trandur>0 order by sy_tmag asc

59 of 60 returned rows had a product in the local SPOC index. The first matching filename for each TIC defines the frozen manifest. Source URLs are constructed in reference.py. MAST SHA-256 values are in results.jsonl. Compare hashes before interpreting differences. The original padded HDUs were checked by 32-bit one's-complement sums because Astropy emitted CHECKSUM warnings on extensions lacking DATASUM.

Run from repository root with Python, NumPy 2.3.5, SciPy 1.17.0, Astropy 8.0.3, curl, JDK 21 and Kotlin 2.0.21 in a fresh checkout.

    D=repair_audit/rc123_observed
    python3 "$D/extract.py"
    kotlinc Bench.kt -d bench.jar
    mkdir observations
    (cd observations && python3 "../$D/reference.py" "../$D/targets.json" > measured.jsonl)
    kotlin -cp bench.jar BenchKt observations/*.fits > measured.txt
    python3 "$D/compare.py" observations/measured.jsonl measured.txt

Kotlin columns are filename, TIC, sector, TIMEDEL in seconds, number of accepted rows before detrending, period in days, SDE, engine status and supported epochs. INVALID indicates parser rejection. The harness extracts the production parser, detrending and period search verbatim. It excludes Android, network selection, secondary vetting and pixel analysis.

Before the CONTINUE fix at 2f19bd0, 10 files were rejected and 47/59 periods matched within 1%. After the fix all 59 row counts agree with the independent reader and 56/59 match with significant engine status. Astropy BLS recovered 54/59 using a different search grid and detrending. The 1% comparison is descriptive and does not change application thresholds. Unrecovered by Kotlin were HAT-P-37 b, TOI-6158 b and Kepler-785 b. No catalog period was passed to either search.

These are selected deep, short-period positives, reused to diagnose the parser. This does not measure false alarm probability, sensitivity to shallow transits, or performance on an untouched holdout. No planet confirmation or claim of algorithmic superiority follows.
