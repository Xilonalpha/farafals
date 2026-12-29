# Exploratory multi-period search

Run this extract.py instead of the parent extractor from repository root. Compile Bench.kt in the same way. To reproduce the five TOI-663 sectors, run the parent reference.py on this targets.json from a clean directory, then run BenchKt on the five FITS files in filename order. For holdout.txt reuse the 120 holdout FITS files. Output columns are filename, pass, retained samples, TIC, sector, TIMEDEL seconds, initial quality-filtered rows, period days, SDE, engine status and supported epochs.

The second and third searches mask only the previous fitted transit box on retained observations. They never add data. The same BLS thresholds are used on every pass. Additional trials and the modified window function affect significance. Neither the primary nor residual peak alone establishes a planet. In particular 30/60 TOI FP targets in the earlier sample yielded significant second peaks and 19/60 third peaks. This sample informed the development of the masking feature, so it is exploratory for that feature.

NASA pscomppars query on 2026-12-18

    SELECT pl_name,pl_orbper FROM pscomppars WHERE hostname='TOI-663'

TIC 54962195. Known periods in days are 2.598902 (b), 4.6955507 (c), 7.1027268 (d). All three recovered within 1% in sectors 9, 62, 89 and 100. Only b recovered in 35. In sector 100 c ranked first. No catalog period was passed to BLS. The independent single-peak Astropy reference in measured.jsonl is relative to c only.
