# The sensitivity cost of conditioning on overlapping catalogue clocks

The previous experiment, on two already archived public regression targets, removed 23 of 27 jointly positive descriptive control-score instances by modelling A-only catalogue clocks. This is not sufficient grounds for an operative veto: genuine overlapping signals may become difficult to distinguish. We therefore quantify the fixed-clock information cost before any independent deployment, without a new search, any protected access, or reuse of B to optimize an ephemeris.

For the whitened primary template x and the nuisance matrix M the efficient Fisher information for its signed linear depth is ||(I-P_M)x||². Enlarging M cannot increase information. In the fixed covariance model, its ratio after/before conditioning equals (SE_before/SE_after)²; the expected signal-to-noise ratio at a fixed true amplitude is the square root of that ratio. This is a linear-model conditional sensitivity calculation, not calibrated detection power.

The predeclared comparison includes all 98 existing sealed A geometries and all three existing covariance models, in both A and B observation arrays (294 fits per side per model variant). The original Kotlin finite-exposure transit profile, grouped OU factor and original normal solver are reused. Independent Python innovations whitening, QR and scalar projection verify the depths, errors, signed z, gains and information ratios. All 1,176 fits are finite. Maximum relative-information-ratio absolute difference: 5.18e-14; maximum signed z difference: 2.95e-12. Repeated Kotlin output and independent verification are byte-identical.

| Descriptive loss of efficient information | A (294) | B (294) | Total (588) |
|---|---:|---:|---:|
| at least 10% | 119 | 54 | 173 |
| at least 50% | 31 | 11 | 42 |
| at least 90% | 4 | 3 | 7 |

Minimum retained relative information is approximately 0.009998 in A and 0.019164 in B. For an otherwise identical fixed-depth signal the corresponding conditional expected SNR can be reduced to about 10% and 14% of its baseline value. A residual route with zero nuisance template in A has unchanged information. Observed primary z>=3 falls below 3 in 191 A and 97 B route/model instances; these are not independent planet counts or loss estimates. Nominal known-clock fits can remove the astrophysical signal itself; those reductions do not prove a false positive. No true-signal injection, blind detection, empirical noise estimation or null adjudication occurred in this experiment.

**Decision:** retain catalogue-conditioned evaluation as an experimental attribution diagnostic, not a universal subtractive veto or a candidate promotion criterion. In operational research the entire unconditioned signal/evidence must remain available, particularly when a possible independent candidate is close to an existing clock. An equal-false-alarm comparison on genuinely independent eligible hosts is still required. The current two public regression targets are not an independent population. No FAP, FPP or NFPP is available. Production, protected cohorts, and APK unchanged.

Reproduce with RunPrimaryInformation.kt, the original three grouped Kotlin sources and the pinned A/B INPUT.bin and KNOWN.tsv from research/terminal-joint-catalog-condition. Compile with Kotlin 2.0.21, JVM17; execute each side twice and compare outputs. Run verify.py twice with OPENBLAS_NUM_THREADS=1, compare JSON. Exact source, result and local output SHA-256 are in SHA256SUMS.txt. The detailed row outputs are preserved privately with the existing observations, not republished.
