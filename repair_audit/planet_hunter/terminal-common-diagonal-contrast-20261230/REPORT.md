# A source-backed common diagonal contrast for the fixed-box lanes

Two previously authorized, actual Kotlin worker fixtures in artifact 18267015563 of run 52810766364 were recovered byte-identically. On their terminal branch reviews every A seal/hash, score bit and A-only status was independently checked: 24 Astropy native ranks and 56 Kotlin alternate ranks, all finite; not independent samples. They arose from different A shortlists. Exact IEEE trial-period overlap is 0 of 15 union ranks in INDEX_ROSTER and 3 of 62 in KNOWN_HOST_RESIDUALS. At the three shared periods the A-box durations agree, but circular epochs differ by 1.59–9.55 minutes and relative-depth estimates by 10.16–155.05 ppm. The raw score maxima are therefore not interchangeable.

## Algebra and actual implementation

On the exact tested source 9a30c8745c3864ed0dd327f7b77d156969946d9c:

* `app/src/main/cpp/astropy/bls.c`, function compute_objective, computes L=Win*d²/2 and se²=1/Win+1/Wout, where d is the fitted in/out flux difference and weights are inverse variances.
* `TessFitsLightCurveEngine.kt` lines 1726–1736 and 1859–1888 computes W=sum of the same inverse variance weights, centers the flux by the weighted mean and computes SR=|sSum|/sqrt(Win*Wout) for a selected dip window. Since sSum=−d*Win*Wout/W, the exact identity is **Q=W*SR²=d²/se²**, the diagonal-weighted improvement in χ² when fitting two means rather than one. Astropy gives that same contrast as Q=2L*(Wout/W), not simply 2L. This identity is for the same fixed window and the same diagonal noise weights; it does not make different optimized windows identical.
* `AstropyBls.kt` lines 137–155 preserves the same 1/error² weights for all points; its median shift does not change the in/out contrast. `HunterSurveyRunner.kt` lines 1996 and 2091 call both refits on the same residualA in the terminal branch. The observed rank receipts all say WEIGHTED_FLUX_ERR and usesHoldoutFlux=false.

The sealed Astropy records permit independent inference of Win=2L/d², Wout=1/(se²−1/Win). Across each set of 12 ranks the reconstructed total W has relative spread 0 and 6.75e−14. Float versus 80-digit Decimal calculation on exact binary inputs agrees within 2.10e−14 relative in W and 1.05e−14 in inferred Kotlin conditional z=SR*sqrt(W). No raw total-weight readback was performed here; the consistency is not an independent verification of the photometric weights.

In the 3 actual common-period ranks the inferred Kotlin/native conditional z ratios are 0.95260, 0.99152, and 0.99254. The selected native maxima are 19.87 and 44.76, versus inferred alternate maxima 14.94 and 31.83, but the maxima select among different candidate sets and cannot establish superiority. The native L/(Q/2) ratio is 1.00192 throughout the first case, varying from 1.00412 to 1.02455 in the second. There are zero observed native-rank order inversions between L and Q/2 in these two cases, which is not guaranteed in general.

## Remaining work

This provides a mathematically justified shared *fixed-box diagonal contrast*, not a homogeneous terminal statistic for morphology, coherent templates, correlated noise, spatial vetting, adaptive rank and residual routes. Exact raw weight custody, complete fixed-window and lane opportunity classification, plus independent whole-family null calibration remain required. Do not select the largest observed z across these different lists as a calibrated probability. Both actual end-to-end decisions remain unchanged, without promotions; no target or threshold changed, no protected data accessed, no new photometry, no APK. FAP/FPP/NFPP remain unavailable.
