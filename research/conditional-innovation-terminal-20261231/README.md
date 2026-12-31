# Experimental A-only innovation and coherent B confirmation
**Research only; not connected to the Android application.** No production thresholds, catalog eligibility, candidate promotion, or the original frozen statistical acceptance protocol are modified.

This Kotlin JVM harness implements:
- gap-aware AR(p) fitting with order selected using observations A only, fixed before B;
- identical linear innovation filtering of the B flux and exposure-integrated template;
- a conditional empirical-innovation model using A residuals, sharing each model draw across the complete declared set of fixed B templates;
- a primary-vs-phase-control profile contrast robust to removing any single transit template, on identical observed B samples; selected-order history requirements avoid dropping otherwise usable cadences.

The contrast is defined under an approximate fixed-noise model: H = max(0,N)^2/(2 sigma_A^2 I), with N the signed template/flux contrast and I the squared centered template norm. The score is min(H_full, H_omit each event) minus max(H_phase controls). The B ephemerides are not searched or adjusted. This is a declared local confirmation family, not the complete adaptive Hunter search. Missing or invalid templates are unavailable. The empirical innovation law and score have **not** been certified on independent astronomical null controls; neither scores nor hypothetical model quantiles are FAP, FPP, or NFPP. No thresholds are proposed for activation.

The harness can compile with ordinary Kotlin/JVM 2.0.21:
    kotlinc Innovation.kt -Werror -include-runtime -d innovation.jar

It expects local development-only binary series and existing A-sealed candidate manifests, not production data. The numerical input format is big-endian int32 row count followed by (BTJD double, normalized flux double, positive uncertainty double) per row. Modes A, B, NULL, ROBUST operate on the predeclared research roster only. All target identities, observations, actual result tables and protected populations are deliberately excluded.

Research context: ARPS/TCF (doi:10.3847/2041-8213/ad0844; doi:10.3847/1538-3881/ad29f0), with limitations on transfer to weak signals (arXiv:2610.02629). This harness does not claim to implement full ARIMA/TCF or to reproduce their significance calibration.

Do not integrate into production without a prospectively frozen complete terminal-family contract, validated conditional noise law and independent observational controls, with the original 97.5% statistical standard and user authorization unchanged.

`ROBUST_TYPED` preserves every measured row exactly and extends an unavailable
row with a reason and the number of filtered event contributors. The reasons
distinguish insufficient event geometry from nonpositive main, omission, or
phase-control information. An unavailable row has no numeric score. It may be
recorded as a deterministic structural rejection only when the separate
original Hunter coverage receipt proves the unchanged required gate failed.
An unavailable score alone is not a negative control and cannot establish
a terminal FAP. The original `ROBUST` output format remains unchanged.
