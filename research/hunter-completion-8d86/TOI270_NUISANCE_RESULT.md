# Fixed-A nuisance prediction: public TOI-270 development regression

The prior exact native Hunter case (`PUBLIC_TERMINAL_259377017.md`) identified one B phase-0.75 control coincident with an independently timed S97 TCE_3 transit. This is a **post-hoc development investigation**, not an independent population or a new preregistered acceptance rule.

Before fitting, froze [plan](TOI270_NUISANCE_PLAN.json) SHA-256 `0761cb3598ecc1aaf337d477e376fde579d9bfd4b988b4162b0afbd8e20bee3c`: original 30,304 A / 28,918 B native cadences; blind primary A clock; BOTH other S97-only official TCE templates; the three existing white/OU reference models; all three signed nuisance-depth offsets (−1.96, 0, +1.96 conditional standard errors). No B timing, noise model, depth, or threshold optimization. Report everything; no candidate promotion. Source commit `295737a2d269415838cda64dd3005bfb4aaacc9b` and exact SHA-256s in plan. A-only the existing `HunterCorrelatedTransitDiagnostic.fit` and `HunterJointTransitDiagnostic.FixedTransit.exposureProfile`, actual Kotlin sources plus exact original `RawFitsCadence` type declaration, compiled under Kotlin 2.0.21, JVM17. The A fit receipt is written before reading B. B templates use only B timestamps; apply predicted A depth to the B flux in a separate diagnostic and re-evaluate the exact independently reproduced original sector test.

| Nuisance template from A | Reference covariance | A depth ppm | Conditional error ppm | B primary / phase 0.75 hit, all 3 offsets |
|---|---|---:|---:|---|
| TCE_2 | White | 2983.01 | 94.06 | 7/7, 1/8 |
| TCE_2 | OU 400 ppm, 0.02 d | 2940.29 | 158.20 | 7/7, 1/8 |
| TCE_2 | OU 1000 ppm, 0.08 d | 2801.49 | 286.33 | 7/7, 1/8 |
| TCE_3 | White | 1097.68 | 70.63 | 7/7, 0/8 |
| TCE_3 | OU 400 ppm, 0.02 d | 1058.42 | 110.79 | 7/7, 0/8 |
| TCE_3 | OU 1000 ppm, 0.08 d | 984.35 | 169.10 | 7/7, 0/8 |

Unmodified B: primary 7/7, phase 0.25 0/8, phase 0.5 0/6, phase 0.75 1/8. All 9 TCE_3 A-only sensitivity conditions remove that specific hit while preserving 7/7 primary and all other controls. TCE_2 is a useful specificity contrast: all 9 leave the hit. Independent OU innovations + NumPy least-squares reproduced all six actual Kotlin fits (max coefficient absolute discrepancy 2.256e-17, max conditional error discrepancy 6.235e-19); exposure profiles agree within 2e-10. No new search or recalibration undertaken. Supports the physical explanation, not a population-wide improvement, no claim of validated causal source. Ephemeris covariance, TTV, limb darkening, full stochastic uncertainty, and across-sector dependence remain unmodelled; ±1.96 is a diagnostic conditional amplitude range, **not** a calibrated 95% or 97.5% interval.

## Reproduction

Use original public run `52355857752` custody and the exact pinned public inputs (`public-confirmed-host-inputs.py` if absent). At the source revision in the plan, use `prepare_a_only.py <app/src/main/java/com/synthesis/engine/xilon> <custody> <pinned-input-dir> <new-work-dir>`, with existing independent audit Python code available. It regenerates and verifies A/B binary inputs and extracts the actual original data-class declaration only. Compile untouched `HunterJointTransitDiagnostic.kt`, `HunterCorrelatedTransitDiagnostic.kt`, generated `ExactRawFitsCadence.kt`, and `RunAOnlyNuisance.kt` with Kotlin 2.0.21, target JVM17, Kotlin stdlib and org.json 20240303. Execute `com.synthesis.engine.xilon.RunAOnlyNuisanceKt <work-dir>`, then `python check_a_only.py <work-dir>`. All operations were executed on real archived photometry, no APK or protected data. `fit-A.json` hash `38703a6da54d1cd6976099813de3789e190381e2669503730c75e7d84519d2c6`; result JSON hash `d80953418fa1cff5a3046f17775e30e58e60a871b88df959785895e116c2084a`.

The production result stays **B_CONTROL_ALERT**. Before any such subtraction influences promotion, freeze an A-only nuisance-identification/uncertainty protocol that includes unknown and overlapping signals, compare its sensitivity at equal whole-pipeline false-alarm rate, and validate on independent controls. Do not select or mask a window after examining B. No FAP, FPP, NFPP or certified independent null unit obtained here.
