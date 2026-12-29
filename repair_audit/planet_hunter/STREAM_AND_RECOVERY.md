# Hunter index integrity and residual search

Parent a92c257fd7813b1b6dd6e534d8395ddc1a867f18. Native search thresholds,
candidate notifications and production masks remain unchanged.

## Sector intake

HunterSurveyRunner now uses the resumable transport's owned disk file and
checks the raw digest again while reading UTF-8. PlanetHunterPolicy retains
one overlapping window of filename width minus one, so even an index without
newlines cannot force a whole-script String. Duplicate references preserve
order. A later conflicting filename disqualifies that TIC for this sector,
even if the original filename occurs again. HunterMastIndexCache checks the
digest on cache hits, writes a synced temporary file and replaces atomically.
A cancelled or changed source cannot replace an existing valid entry.

Reproduce from repository root with Kotlin/JVM and Python:

    python3 repair_audit/planet_hunter/replay-index-stream.py OUT

Four official STScI sector scripts, checksums in replay-index-stream.py.
An independent Python reader verifies the two filenames on each command,
then checks every ordered TIC and filename from Kotlin on a 32 MiB JVM heap.
Results in index-stream-results.txt, sectors 1/2/97/98, 57875 records.
The JVM regression also feeds over 10 MiB without line breaks and checks
cancellation and corruption. The real scripts are smaller than 10 MiB.
The heap setting applies only to the standalone reader. Maps and the sorted
target roster still scale with unique TICs. The transport takes a signed Int
ceiling. A minimum of 1000 unique products does not prove completeness.
These measurements do not establish population sensitivity.

## Independent check of a new masking hypothesis

Hypothesis: a stronger astrophysical period may hide the injected signal.
Compare the first peak with a nested search of up to three peaks using the
existing mask and residual retention gates in the numerical engine. This
deliberately tests masks of unvalidated peaks offline. It cannot change
production eligibility. Use the same three hosts, injected ephemerides,
trapezoid, exposures, depths and strict half-duration endpoint criterion as
WEAK_PAIRED_INJECTION_PILOT.md. Here Kotlin uses native detrending, a fixed
1025-point log grid from 0.900 to 0.965 d and the first two sectors together.
All A peaks are frozen before loading the third sector. Holdout photometry
includes the injected signal and retains the original background, without
suppressing any competing signal. The binary is a stress case.

Use the nine original 120 s MAST light curves in kotlin-coherent-control-products.tsv
for TIC 100100827, 309658221 and 388857263. Use the MAST download URL
https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F
followed by each filename. The replay verifies the SHA, TIC, sector, flux
column, quality, uncertainty and cadence. Run:

    bash repair_audit/planet_hunter/run-weak-residual.sh FITS_DIR > actual.tsv
    diff -u repair_audit/planet_hunter/weak-native-residual.tsv actual.tsv

| Synthetic depth | Timing match in discovery and holdout, peak 1 | Same criterion, any reached peak | Matched peak with REPEATED holdout |
|---|---|---|---|
| 75 ppm | 0/3 | 0/3 | 0/3 |
| 600 ppm | 1/3 | 2/3 | 0/3 |

At 600 ppm the additional WASP-18-host rank 3 had maximum holdout timing
error 7.65 minutes, but 6/22 events and four control hits. The Proxima
rank 1 had 23.10 minutes error and 6/28 events. The repeated WASP-18
rank 1 is also present at zero injection, and does not match the injection.
Zero-depth rows use NA for match flags. Their distances refer only to the
counterfactual timing. The weak Proxima run reached only two ranks due to
residual gating. This is a finite post-PDCSAP stress test. See the [NASA
flux-level protocol](https://ntrs.nasa.gov/citations/20170009551) for the
distinction between injected and observed signals. It does not estimate
FAP, completeness, discovery priority or performance on an Android device.

## Integration and audit

SQLite staging now rolls back DDL on a schema conflict and closes the handle.
The mixed catalog keeps an anonymous Pure TIC row with a physical period
even if a TOI exists on the same host. Exact finite positive periods contribute
to the fallback identity. The chart generation changed to v3. This preserves
hypotheses and does not establish distinct planets. Epoch and upstream
deduplication remain limitations. The associated Robolectric test exercises
two same-label periods, duplicate and null/zero controls on a named host.

700 JVM debug tests in 183 XML suites passed with zero skips. The audit
ledger adds 40 partial reconciliations, including 35 test-specific entries.
SCI-500's historical bare Mars 499 acceptance is contradicted by the current
signature and table checks. Test-level claims do not validate complete modules.
The inventory tracks 684 Kotlin files. Android instrumentation, physical
sensors, long-running power-management behavior and real Play transactions
remain separate acceptance steps.
