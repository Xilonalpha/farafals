# Exact indexed synchronized terminal rank at the nominal calibration size

This extends the already verified set-valued rank implementation, not
Hunter's detection algorithm, scientific thresholds or null protocol.
The computational problem was the direct row-by-row, route-by-route
comparison at 10,000 rows. The new implementation indexes coordinate
prefixes in blocks of 256 point indices, intersects inclusive prefixes
at point level, then counts unique owning observations. A point belongs
to the intersection iff that same route meets every coordinate. Counting
owners only after intersection avoids splicing coordinates from distinct
routes or counting repeated routes as independent observations. Signed
zero is canonicalized for sorting, ties inclusive. The final cumulative
histogram gives exactly the old inclusive rank. All original validation
checks remain. The direct original implementation is retained as a test
oracle. Default stdout matches the original JSON byte-for-byte; the
optional --scale workload is written to stderr without a probability.

Actual Kotlin/JVM 2.0.21 target17:
- All 4,095 original exhaustive finite matrices equal the direct oracle.
- 24,570 row permutations, 4,095 dominated-route and 4,095 scalar checks
  pass with the indexed path; six malformed/unqualified cases rejected
  identically. Signed zero ties checked directly.
- A separate 200-row, six-coordinate workload agrees in full with direct
  rank; then 10,000 synthetic rows, two six-dimensional lanes and 47,365
  finite abstract vectors evaluated, including reverse-row ordering.
- Two runs with -Xmx256m complete in 4.174 and 5.905 seconds on the
  research host (including small oracle, full forward and reverse large
  ranks); process peak RSS 269,716 KiB, not measured Android memory.
- Complete indexed rank-sequence SHA-256:
  f1b033b046cea037d2f758fd08e78697bb8a517f14fa6bf9671cdfad8c31f94a.
  Output repeated byte-identically. A supplementary deterministic
  stride-137 direct NumPy oracle independently scans every candidate
  point across the complete 10,000-row workload for 73 fixed anchors:
  73/73 minima agree.
- This is synthetic mathematical data, not simulated or real photometry
  and not an independent null population. No exchangeability or
  astronomical statistical validity is inferred. The same full-family
  scope/eligible-null requirements remain unsatisfied; no FAP, FPP or
  NFPP, no sensitivity increase, no production or protected access.

Reproduce: compile FrontierRank.kt (Kotlin JVM 2.0.21, target17), run
java -Xmx256m -jar indexed.jar --scale > result.json 2> scale.tsv;
python SCALE_ORACLE.py scale.tsv. Compare result.json with the existing
reference KOTLIN.json; scale.tsv contains exact deterministic anchors, not
private source identifiers.
