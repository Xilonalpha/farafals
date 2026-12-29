# TOI-270 joint A-only nuisance forecast with propagated covariance

Research-only follow-through to the previous distinct-planet control-alert investigation (80ad117). All three already frozen templates are now fitted together on A, not one at a time or chosen based on B. The B-sector timing, period, duration, original depth gate, controls and thresholds are unchanged. The same known development case is **not** an independent detection or calibration unit.

## Exact Kotlin and independent numerical verification

Frozen plan SHA-256 `42625f103627442cd255ff1ad6ecec59bc848837f3cb85777ad154cfc5a53521`, prior plan and original source/FITS/prepared-input hashes are in PLAN.json. The original, unchanged `HunterCorrelatedTransitDiagnostic.solveProfiles` accepts arbitrary fixed columns. The JVM research wrapper invokes that actual private method with three templates and reads its original inverse normal matrix routine (reflection, no application code edit). The A-only output was closed before B was opened. Three Kotlin fits: 30,304 real A rows, intercept/slope and three fixed exposure-integrated template depths, all three previously fixed white/OU reference models. No B ephemeris, nuisance coefficients or hyperparameters are estimated. Independent irregular-time innovation GLS / NumPy least squares reproduces coefficients within 2.342e-17 and covariance within 2.647e-22. These are fixed-model conditional uncertainties, not estimated stellar noise or timing uncertainties.

The subsequent B diagnostic invokes original Kotlin `supportedEpochs`, `predictSector`, `SectorCheck` and full `TransitShape.kt` from source commit 295737a2, without changing any declaration bodies or threshold. The exact declaration slice and source hashes are verified by extract_fixed_sector.py. It uses 28,918 original prepared B rows and fixed joint nuisance predictions. All 16 phase-count pairs agree with the independent Python calculation.

| Reference model | A TCE2 depth (ppm) | A TCE3 depth (ppm) | B primary supported/covered | Phase 0.75 hits |
|---|---:|---:|---:|---:|
| Unchanged original | — | — | 7/7 | 1/8 |
| White | 2998.35 | 1120.81 | 7/7 | 0/8 |
| OU 400 ppm, 0.02 d | 2951.91 | 1074.08 | 7/7 | 0/8 |
| OU 1000 ppm, 0.08 d | 2803.40 | 986.24 | 7/7 | 0/8 |

Other phase controls remain 0/8 and 0/6. The original screen returns CONTROL_ALERT, and all three counterfactual screens return REPEATED. The raw existing worker verdict stays CONTROL_ALERT. This is not a new whole-worker run, production adoption, or a confirmed source attribution.

## Prediction uncertainty including cross-sector dependence

For an A-only fixed-design GLS estimator, C_beta = (X_A' C_A^-1 X_A)^-1. Let H_B be the two positive, frozen nuisance exposure-template columns and L select their depth coefficients. With corrected B flux Y_B + H_B L beta_A, the repeated-sampling covariance under the fixed joint reference noise model is

C_B + H_B L C_beta L' H_B' + H_B L Cov(beta_A,Y_B) + Cov(Y_B,beta_A) L' H_B'.

For strictly ordered A and B timestamps, stationary exponential OU cross-block covariance factors as u_A v_B', where u_A = amplitude² exp(-(t_A,last-t_A)/tau), v_B = exp(-(t_B-t_A,last)/tau). Thus Cov(beta_A,Y_B)=C_beta X_A' C_A^-1 u_A v_B'. The same innovations transformation computes the A projection; an O(n) irregular-time recursion computes the B contrast variance. A dense synthetic small-matrix check verifies the algebra and sign of the cross terms independently; it is **only a numerical test**. Relevant original methodology: [Foreman-Mackey et al. 2017, exponential covariance](https://doi.org/10.3847/1538-3881/aa9332), and [Rasmussen & Williams 2006, Ch. 2](https://gaussianprocess.org/gpml/chapters/RW2.pdf).

The following additional diagnostic is not the nonlinear Hunter robust screen: for all 29 covered B events (7+8+6+8), the inside and common-outside inverse-reported-variance weights depend solely on frozen timing, B timestamps and reported errors. With w the difference of these normalized weights, report w'Y_B, w'corrected B and full conditional variance w'C_corrected w. All 87 event/model contrasts retained. The previously documented 0.75 alert at BTJD 4031.517804792 has 47 rows, raw linear contrast 795.41 ppm. Joint forecast shifts it to 113.34, 142.13, 195.97 ppm respectively; conditional total standard errors are 200.63, 333.62, 905.79 ppm. Maximum standard-error inflation over all events is 2.475%, 2.193%, 0.678%. A/B gap 0.216665 days. The two A nuisance depth conditional correlations are 0.01028, 0.00758 and 0.00114. Largest absolute cross-sector covariance contribution in these specific contrast variances is 0.0773 ppm². Small conditional cross terms do not establish actual intersector independence: nonstationarity, astrophysical timing, preprocessing and common instrumental terms are not modeled here.

This supports testing a prospective distinct-planet nuisance handling mechanism rather than indiscriminate control veto removal. Selection must be predeclared on A, include all admissible distinct templates, preserve B independence, propagate uncertainty, and be evaluated on independently qualified targets and nulls at matched false-alarm operating points. The existing same-target result cannot meet those conditions; no threshold or production changes, no FAP/FPP/NFPP, no candidate promoted. Protected populations untouched.

## Reproduction
Use original public TOI-270 custody artifact from 295737a2 and the prior A-only regression preparation (80ad117); reconstruct exact binary A/B inputs in a sibling nuisance directory with prior hashes, and retain the three pinned Kotlin sources plus ExactRawFitsCadence.kt from that earlier preparation. Copy TransitShape.kt exactly from original 295737a2, then run extract_fixed_sector.py. Compile RunJointNuisanceA.kt with original HunterCorrelatedTransitDiagnostic.kt, HunterJointTransitDiagnostic.kt and ExactRawFitsCadence.kt (Kotlin 2.0.21 JVM + org.json). Execute with this directory, producing FIT_A_JOINT.json before any B access. Independently run check_joint_nuisance_covariance.py with the existing verified physical.py on PYTHONPATH. Compile and execute RunJointNuisanceB.kt with the extracted sector declarations, original TransitShape.kt and transit/profile model sources, then verify_fixed_b.py. Use a fresh output directory to avoid overwriting the sealed A fit. Original FITS not republished. No APK or Android hardware claim.
