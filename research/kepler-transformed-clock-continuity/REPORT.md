# Kepler false-alarm transformation clock continuity

This bounded continuation tests whether independently released Kepler DR25 nominal and transformed TCE outputs preserve compatible periodic clocks on the same host. It does not characterize the unconditional false-alarm law of Kepler, nor the terminal Hunter statistic. The transformation procedures and their limitations are described in [KSCI-19114-002](https://exoplanetarchive.ipac.caltech.edu/docs/KSCI-19114-002.pdf) and [Thompson et al. 2018](https://doi.org/10.3847/1538-4365/aab4f9). In particular inversion can retain symmetric variability, while scrambling can retain or alter periodic artifacts. We test compatibility, not causal origin.

The criterion in PLAN.json was fixed before execution. Use the same host, non-rogue nominal TCEs only, finite positive periods and durations, finite epoch and nominal stellar observing span. For each integer ratio k in {1,2,3}, compare the shorter period P_s and longer P_l. Require N=floor(span/P_l)>=2 complete long cycles, and require |N(P_l-k P_s)| <= half the smaller duration in days. This is diagnostic geometric compatibility, not a significance threshold or error model. For inversion only, whose timestamps are not reordered, also compare the nearest shorter-period clock to the longer-period epoch and propagate its signed residual over those N cycles; both endpoints must lie in the same half-duration bound. This uses the nominal duration of the observing interval as an extrapolation baseline from the reference epoch, not proof of actual cadence coverage. Scrambled time coordinates do not support this epoch interpretation. Multiple ratios or nominal events may match; the union count is not the sum of ratios.

Across 32,534 non-rogue nominal events on 16,736 hosts and 87,768 transformed events with metadata, 75,433 transformed records have complete eligible same-host nominal geometry. All 617,322 tested pair-ratios agree with a separate exact rational arithmetic implementation. Both complete executions gave byte-identical JSON. No observations downloaded, target-specific requests, private roster joins or protected access.

| Transformation | Eligible transformed events | Period continuity (any ratio) | Distinct matched hosts | Period and phase continuity |
|---|---:|---:|---:|---:|
| INV | 15,031 | 4,825 | 3,674 | 109 |
| SCR1 | 21,534 | 1,669 | 1,403 | not comparable |
| SCR2 | 21,533 | 1,880 | 1,515 | not comparable |
| SCR3 | 17,335 | 323 | 281 | not comparable |

The 109 inversion records meeting both period and phase criteria are all classified FP by the official Robovetter. Eleven of 17 inversion PC records, 64 of 656 SCR1 PC records, 66 of 642 SCR2 PC records, and six of 720 SCR3 PC records match a nominal period/harmonic under the diagnostic. This does not identify a real planet in transformed data, nor demonstrate that a particular match is a shared physical source or instrument artifact. The markedly different recurrence pattern is empirical evidence against regarding inversion and scrambling as interchangeable, independent null replicates solely because both alter the real time series. The denominator is conditional on released TCEs and eligible geometry, not all searched targets; these are neither false-positive probabilities nor calibrated null exceedances.

Reproduce with the pinned original public files in the prior two research packages, then run audit.py twice. No Hunter thresholds or algorithms changed. These diagnostics do not replace the required joint null calibration, and no FAP, FPP or NFPP is available.
