# Discovery-only multisector timing, explicit integer-gap aliases

This is an offline known-target diagnostic, not an accepted alert, a detection claim or a FAP estimate. These research paths do not change the app. Each case uses three temporal **nonoverlapping** 120-s TESS SPOC PDCSAP products. TIC, sector, cadence, FITS integrity and SHA-256 are checked. Discovery bands and sectors were fixed before this replay and there is no reference period/epoch input. Prior exploration of some sectors (notably GJ 367 sector 36) means this is temporal holdout without flux reuse in the fit, not a fully untouched target benchmark.

| TIC / target | Discovery | Held out | BLS band |
|---|---|---|---|
| 34068865 / GJ 367 b | 9, 35 | 36 | 0.20–0.35 d |
| 261135533 / TOI-6255 b | 16, 56 | 83 | 0.20–0.35 d |
| 410153553 / LHS 3844 b | 101, 102 | 103 | 0.35–0.60 d |

The complete exact [MAST CAOM](https://mast.stsci.edu/api/v0/_services.html) replies, including pagination, are preserved in `multisector-orbit-mast-index.json` (16, 5 and 24 proposal/product rows respectively; multiple data products may belong to one sector). The [TOI-6255 discovery publication](https://doi.org/10.3847/1538-3881/ad5a7d) discussed TESS sectors 16 and 56; the additional sector 83 product is identified in MAST rather than inferred from that article. The GJ 367 discovery/characterization literature includes [Goffo et al.](https://doi.org/10.3847/2041-8213/ace0c7). The use of integer cycle-count alternatives is motivated by the alias problem described by [Cooke et al.](https://doi.org/10.3847/1538-3881/adcac6); our two-stage local implementation is not their period-validation procedure.

## Procedure

1. Run the existing 16,384-grid production BLS against each discovery sector independently. Refine each around its own seed using the previous finite-integration timing diagnostic and conditional epoch-period Hessian covariance. A Hessian is local, so a wrong harmonic, sampling, correlated noise and alternative BLS peaks can invalidate the result.
2. Enumerate the complete integer cycle-gap range *within* overlapping 5-standard-error local period neighborhoods and a similarly prespecified epoch-gap allowance. This is a fixed engineering search envelope, **not** known confidence coverage. If no intersection, missing local fit, inadmissible covariance, out-of-budget or multiple plausible aliases, record abstention instead of choosing a holdout-favored alias.
3. For each integer gap k, set F = [[1,k],[0,1]], r = b − F a, S = C_b + F C_a Fᵀ. The local mismatch is rᵀS⁻¹r. Conditional joint estimate at the first anchor is a + C_a Fᵀ S⁻¹r; its covariance is C_a − C_a Fᵀ S⁻¹ F C_a. A mismatch or first-vs-second separation of 9 is used only as a **diagnostic** guard, not a threshold calibrated against a null or supplied to production.
4. Freeze discovery-only epochs and periods before parsing/detrending the held-out product. Evaluate against the unchanged production independent-sector validator using the **same discovery-1 BLS duration and depth** for each variant, and the same built-in ¼, ½, ¾ phase controls. Separately report a ⅛-phase challenge. It shares the same sector; it is not an independent trial or estimated specificity. Report the conditional timing uncertainty at the held-out midpoint cycle without expanding the held-out windows.
5. The local alias list cannot rule out integer harmonics of a different BLS peak or eclipse mimics; nothing here supersedes Hunter's morphology, signal-quality, false-positive or notification gates. Cross-sector noise independence and a constant linear ephemeris are modeling assumptions; neither nominal fit covariance nor a single successful replay establishes calibration.

## Reproduce

From repository root, `python3 repair_audit/planet_hunter/replay-multisector-orbits.py /tmp/local-fits --kotlinc /path/to/kotlinc` (JDK, Kotlin 2.2.21); use `--self-test` for separate synthetic alias/abstention tests. The wrapper compiles the production FITS/detrend/BLS and sector-validation code extracted from the same commit, not a reimplementation of those pieces. No foreground Android/Worker, device, CI or production activation was demonstrated by this JVM replay.

## Exact replay observations

Nine pinned FITS products were processed, three targets with one temporal holdout each. Counts below are supported/covered transit windows, not statistical independence counts.

| Target | Discovery finding | Holdout single-sector → combined | Phase challenges and conclusion |
|---|---|---|---|
| GJ 367 b | One local gap 2,211, P=0.32192308037019 d. Conditional σ(P)=0.0335 s, holdout timing σ=0.91 min. S35 alone had only 2 supported discovery epochs. | S36 1/70 → 7/69, both CONTROL_ALERT | ⅛ shifted 1/70; strongest built-in control hit count=1 for the joint model. No acceptance. |
| TOI-6255 b | S16 fit available; independent S56 BLS returned no periodic solution (1 supported epoch, zero period sentinel), so no joint solution was formed. | S83 0/101 on S16-only; joint abstained | ⅛ shifted 0/103 for the available prediction. No recovery. |
| LHS 3844 b | One local gap 57, P=0.46293100380839 d. Conditional σ(P)=0.4546 s, holdout timing σ=0.67 min. | S103 38/46 → 41/46, both PARTIAL | ⅛ shifted 0/44, built-in controls 0. No acceptance. |

The deterministic alias test exercises a known gap, variance reduction, incompatible period basins, chronology rejection, ambiguous integer cycles and budget abstention; it passed. None of the three held-out results justifies a new alert.
