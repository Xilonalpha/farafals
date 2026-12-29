# Same-period A-only geometry explains one real B-control-alert difference

The predeclared PLAN.json (SHA a98cef7759148d01d3925c3337b5d9bf5b2c02f10a176b36d54a767c08136ded)
compares ALL four existing same-period standard and native rank-1 pairs
across the three already examined public regression targets, including the
residual pass. Their clocks were determined in A, not optimized from B.
The four paired prepared B datasets are the already independently
reconstructed ACTUAL_DIRECT.bin, SHA dc09e9c60294a83a76b09904836522d887d60551f8efb3a1d9528912ac05eab8.
No new signal search, product acquisition, timing optimization or threshold.

The original fixed-B gate was invoked in Kotlin, using its original
observer to obtain actual event operands, and independently replayed by
the scalar Python implementation. For the same cycle under clocks S,N,
let I be common rows, J rows only in N, and L rows only in S; bS,bN are
the actual original phase baselines. Then by direct expansion:

    D_N - D_S = |I| (bN-bS) + sum_{j in J}(bN-y_j) - sum_{l in L}(bS-y_l)

This compares the actual data, not a local approximation or a hypothetical
refitted timing. The original significance denominator and individually
supported row counts are retained for each geometry.

The complete comparison covers 16 paired phase evaluations, 125 paired
covered events. Kotlin and Python agree on all event identities, row
membership cardinalities and support decisions; all 1,000 numeric
operands are binary64 identical (max absolute difference 0). Both replay
outputs were byte-identical across repeats. No two observations are
counted as independent just because an epoch or method differs.

Three cases have identical primary/covered/control counts (TIC15363900
6/0/0; TIC231717326 pass1 17/17/0, pass2 4/1/0). TOI-270 (TIC259377017)
has identical period 5.658972684994279 d and primary 7/7 in B in both
routes, but the original native A epoch is 12.73268854 minutes earlier.
Exactly one event hit changes: phase 75%, cycle 16. The standard
47-row control has deficit sum 0.03648661516, above required 0.03168876778.
The native 46-row control has deficit 0.02872715042, below required
0.03134031202. The 40 common rows contribute tiny baseline difference
-0.00000603320; 7 standard-only rows removed contribute -0.00644102702;
6 native-only rows added contribute -0.00131240452. Their sum exactly
explains the observed -0.00775946474 deficit change. The earlier
independent event attribution found overlap with a distinct known
TOI-270 TCE3; no causal claim or catalogue-based veto is made here.

Thus the existing native route avoided a control alert in this one
known system because the A-only fixed geometry changed the actual
control-window membership, not because the period was changed or the
filter was relaxed. This is mechanistic evidence motivating independently
calibrated A-only refinement; it is not demonstration of superiority
at equal FAR, a novel planet, or license to choose the route after
examining B. The other three cases do not gain B repetition. All
original dispositions and thresholds remain unchanged.

Reproduce with prior pinned evidence and exact previously extracted
GateExtract.kt SHA fb13dcbbf84a4573252d8ac547da81a9333373092977983b9af14b26ee409262:
python audit.py <base> > RESULT.json; compile CompareActualGates.kt with
GateExtract.kt (Kotlin 2.0.21, target JVM17); run jar with ACTUAL_DIRECT.bin
and PAIR_CLOCKS.tsv to generate KOTLIN.tsv; run verify.py <this-dir>.
Full result digest is in SUMMARY.json, no raw data duplicated.
FAP/FPP/NFPP remain null; no protected access, provider queries or APK.
