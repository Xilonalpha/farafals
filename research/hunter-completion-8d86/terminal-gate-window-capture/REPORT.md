# Research-only retention of actual fixed-B gate operands

The sealed native/alternate rank B receipt previously conserved counts
and morphology flags but not the continuous numerical operands used by
the actual supportedEpochs gate. A research replay could reconstruct
these from original FITS, but the worker's own evidence could not bind
the exact values. Add an optional callback at the actual event decision,
preserving the existing predicate, order and original overloads.
The actual fixed-B native and Kotlin research rank paths only pass the
callback when private research capture is enabled; ordinary calls do
not emit the additional evidence.

For each phase the compact receipt binds the actual cycle, number of
rows/hits, baseline, robust noise, amplitude, lag-one rho, deficit,
variance, variance inflation and supported flag by SHA-256 over exact
fixed-width big-endian raw numeric words in iteration order. It retains
counts, representability and min/max signed deficit over the original
conditional screening scale. Missing actual execution is explicitly
unavailable, never measured zero. The actual covered/supported counts
are cross-checked before committing the sealed B receipt, and receipt
readback validates the schema/counts/status. Existing original FITS
custody and A seals remain unchanged, and old receipts lacking this
extension remain historical (not upgraded from absent evidence).
No new statistical threshold, FAP/FPP/NFPP, promotion, search,
production or protected population change. This is custody of actual
visited rank-gate operands, not full-family completion.

Local exact-extracted Kotlin/JVM 2.0.21 target17 test: actual public
TOI-270 B prepared input 28,918 original admitted rows and all 66
prior A-fixed clock routes, 7,647 covered event operands matched
original Python receipt sums, thresholds, cycle, hit and row counts;
unchanged normal gate equality checked. SHA-256 of exact preparation
9ac09672a84f50b8b683070ee7dfdf261d2401d072fdab04ace572b352a64992.
Receipt digest cdae7ac15e176054d91e12b98fa6db1f382fcf6b68f18c9ff601fb529afe48ca.
No new data download and no astronomical calibration. Separate actual
app compile/regression CI verifies source integration, not Android
device or scientific validation.
