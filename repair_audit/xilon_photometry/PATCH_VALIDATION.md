# XILON photometry separation, TIC 110996418 / TOI-5171.01, S46

See [original-data baseline and timestamps](TIC110996418-S46.md) and
[source consumer audit](GRAPH_TO_SCIENCE_AUDIT.md). The latter records the baseline
line numbers and separates a repository-wide search from a complete semantic audit.

| Operation | Input | Result on S46 |
|---|---|---|
| Baseline XILON event measurement | Complete verified DVT projection, 15,617 rows | Depth 11,300.5302 ppm, empirical SNR 14.5520752 |
| Baseline DIP (defective) | 160 display points, strongest segment of 2 | Depth 20,955.7161 ppm, empirical SNR 3.8194298; off-event |
| Patched DIP | All 15,617 valid folded DVT rows | Highest screened cluster: 23,699.3476 ppm, score 4.3015220, center −0.0003690 cycles |
| Patched SPARK | All 15,617 valid folded DVT rows, fixed archive period | Depth 9,738.9792 ppm, score 15.1738773, center 0 cycles |
| Chronological native Kotlin BLS | 15,617 quality-accepted original PDCSAP FITS cadences, no supplied period/epoch | Period 15.7994975745 d, epoch 2559.0927740894 BTJD, depth 8,627.9329 ppm, SDE 4.1703563, 2 supported epochs |

An in-phase cluster is not a chronology or a trustworthy estimate of the full
transit depth. The DIP score is a post-selection white-noise statistic; the
MAD describes the entire curve, and a phase-adjacent run can mix epochs. SPARK
scans a box's phase and duration at the already-known archival period; it is
not TLS or a new period measurement. Its score is an uncalibrated maximized
white-noise score, not a Gaussian significance. It uses centered prefix sums over
the sorted circular phase axis, rather than rescanning the entire series at
every trial. Every valid cadence contributes; the old CPU-partition-dependent
upward clipping is not applied. The timing test for this case did not optimize
the grid or adjust the thresholds to match NASA. Native BLS is independent of
the supplied ephemeris algorithmically, **not** an independent set of observations.
The archived TSNR, XILON SNR, DIP score, SPARK score and BLS SDE answer different
questions. No FAP or new discovery is claimed. The previously validated official
SPOC import and release gate are unchanged.

The folded path retains the explicit source PHASE encoding, the conversion to
cycles when needed, the verified exact TIC/sector/TCE, the official table URL and
the BTJD ephemeris metadata only if the header supports it. The API projection
does not include TIME. The independent audit matched every numerical projected
column to the original DVT FITS. The separate chronological path parses TIME
from the actual FITS, records data URI, SHA-256, epoch and (no grouping in this
XILON route) the cadence handling mode. Existing Hunter science is not changed.
The archived/quality-selected flux already has pre-processing; it is not raw
detector counts. The LC parser, positive-baseline detrending and FITS validity
guards remain in effect. No claim is made for completeness outside this target
and sector or for arbitrary grid choices. Only the XILON primary independent
search was switched to native sampling in this lot.

Run the included focused Kotlin test with
`./gradlew :app:testDebugUnitTest --tests com.synthesis.XilonPhotometryResolutionTest`.
It verifies pinning, row count, hours/cycles, exact equality across plots of
0/80/160/320/15,617 points, rejection of graph-only inputs, unexpected DVT units,
wrong event and cancel/replace fences. The existing WASP-126 CI job also pins
and tests the original LC FITS through production Kotlin and continues the older
regressions. Both official FITS can be independently rechecked with
`python3 repair_audit/xilon_photometry/replay-tic110996418.py`.

[HOST_METRICS.txt](HOST_METRICS.txt) is a host JVM measurement, not device or
Compose memory. On this host, each module warmed up five times and then ran
12 exact replays in a separate JVM with a 128 MiB Java heap cap; peak process
RSS includes the JVM, input decoding, JIT and native allocations. CPU is summed
process CPU time, not elapsed time. The BLS measurement is a cold single JUnit
process. Low-RAM Android, concurrent activity navigation on-device and the
Android 11–16 visual/runtime matrix remain separate acceptance checks.
