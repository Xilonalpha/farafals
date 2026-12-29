# Pure TIC Room roster host stress test

This measures **the production Kotlin/Room roster and browser index**, not a
Python or SQL substitute. It is not a phone/emulator benchmark, semantic audit
of other modules, trial of a real catalog service, or scientific evidence.
All fixture rows are generated and exist only for this test. They are never
added to the app or the astronomical catalog.

## Scope and reproducibility

- App revision: `8625a760a63525417e0790baa0311d74f590e248`, tree
  `c24dfa2a12f987d75460b8b4fd1e29343a129653`. Host app runtime JAR SHA-256:
  `384ad10506c0c1572191b075b2854ca144e7c1bee3b7fd3dacddc0acb267c507`.
- Linux x86_64 on AMD EPYC 9V74, Temurin 21.0.8+9, Robolectric 4.16.1 with
  SDK 36 instrumented runtime `16-robolectric-13921718-i7`, SQLite mode
  NATIVE. SDK JAR SHA-256:
  `16f1f751643d1d3d5592008846bbdfc1e57cff15e6ec303d26584de3b6ac25ec`.
- Fresh JVM per size with `-Xms128m -Xmx1024m -XX:ActiveProcessorCount=2`.
  The latter tunes JVM heuristics; it is not OS CPU pinning.
  One observation per size, no variability estimate.
- Physical on-disk Room source DB and a temporary on-disk roster/index. The
  harness inserts by batches of 500, using one distinct synthetic TIC key per
  row. The measuring phase uses the production normalize → physical DAO page
  → roster spool → ranking and 15-row page path. Bundled rows are traversed by
  indexing but excluded from the fixture-query results. Network calls and
  legacy list use through the supplied DAO are guarded to fail.
- Query checks verify exact count, ordering on the first and final pages,
  and a reindex matching exactly 10% of fixture rows. The scratch directory is
  asserted empty after closing the roster. A duplicate-key workload, crashes,
  concurrent writes, process death, and UI frame times are outside this run.

Build the exact app first, using a local layout with its checkout under
`<build-dir>/repo`, Temurin under `<build-dir>/jdk`, Android command-line SDK
under `<build-dir>/sdk`, and the Gradle cache under
`<build-dir>/gradle-home`. With `ROBOLECTRIC_DEPENDENCY_DIR` set to
`<build-dir>/robo-sdk` containing the verified SDK JAR, execute
`:app:testDebugUnitTest` to create the app JAR, test configuration and worker
classpath. Then run:

```bash
bash run-host-bench.sh <build-dir> 10000 50000 100000 200000
```

The runner compiles only `PureTicHostBenchmark.kt` with Kotlin 2.0.21 against
the test worker classpath and package-private app internals (Kotlin friend
path). It never modifies or rebuilds the app. It has a per-size 240-second
timeout and preserves the complete result in `out/rows-N.log`.

## Measurement definitions

- Wall time: monotonic time through the respective phase. CPU time: all threads
  of the test JVM; it can exceed wall time. Reported overall phase excludes
  initialization and insertion. Page latency divides the measured 10-query
  total by ten; no quantiles are claimed.
- RSS: Linux `/proc/self/status` baseline after insertion and sampled peak
  over the measured phase at roughly 25 ms cadence. This is host process
  memory (includes JVM, native code and profiler overhead), not Android app
  memory. Both `VmRSS` sampling and the process-wide `VmHWM` are approximate;
  their reported page accounting may differ.
- Disk: sum of logical live file lengths (not filesystem allocated blocks).
  Scratch peak is sampled at the same cadence and may miss transient journal
  spikes; source DB + WAL/SHM are reported separately after initial staging.

## Results

Numbers are from the standalone host run receipts. MB denotes 10^6 bytes.
| Fixtures | Stage s | Index s | Refilter s | First page ms | Deep page ms | Total wall s | CPU s | Baseline RSS MB | Sampled peak RSS MB | Source DB MB | Sampled scratch MB |
|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|
| 10,000 | 1.18 | 0.53 | 0.24 | 1.38 | 5.09 | 2.03 | 4.72 | 409.17 | 424.98 | 2.64 | 10.41 |
| 50,000 | 2.21 | 1.67 | 0.92 | 0.97 | 15.88 | 4.99 | 9.57 | 407.61 | 440.22 | 11.70 | 54.56 |
| 100,000 | 4.24 | 3.43 | 2.78 | 1.16 | 48.27 | 10.97 | 16.72 | 409.16 | 497.06 | 22.95 | 110.15 |
| 200,000 | 7.17 | 10.68 | 9.38 | 1.06 | 94.00 | 28.21 | 35.83 | 378.20 | 460.16 | 46.03 | 231.45 |

Each selected page holds at most 15 rows, but opening or rebuilding the roster
and filter can take seconds, and a deep OFFSET is slower than the first page.
At 200k fixtures, plan for at least 231.45 MB of working scratch on this
workload, with additional headroom for journals and varying row payloads.
These figures do not justify a target-count cap or an Android capacity claim;
they identify the costs to verify on a physical low-memory phone before release.
