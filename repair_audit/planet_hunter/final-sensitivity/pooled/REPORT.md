# Fixed-A pooled holdout and residual-overlap diagnosis

This applies existing production-numerical Kotlin parsing, native timestamps
with grouped-trend detrending, and existing exploratory four-column OU/GLS
to the same fourteen SHA-verified PDCSAP 120 s observations from the parent
panels. No ephemeris, duration, phase-control shift, or kernel parameters are
fit in B. Each period/epoch/duration in frozen.tsv came from discovery A
alone (B contributes planning span elsewhere, not flux). These are selected
engineering cases, not a population test. The experiment has seven targets,
three fixed noise scenarios, four fixed phases and two data sides; the 168
rows share data and are not independent. For nominal phase the half-phase
template is a nuisance column; for each control the nominal template is
a nuisance column. This is diagnostic control fit, not a null distribution.

| Target | Existing individual B windows | white pooled depth (ppm) | OU400 ppm/.02d | OU1000 ppm/.08d | strongest shifted depth/error in strongest OU |
|---|---:|---:|---:|---:|---:|
| TOI-431 b | 27/42, 1 control | 282 ± 13 | 216 ± 41 | 168 ± 57 | 0.40 |
| LHS 3844 b | 45/46, 0 controls | 4825 ± 127 | 4825 ± 137 | 4831 ± 152 | 0.11 |
| TOI-519 b | 0/18, 0 controls | −1569 ± 1149 | −1566 ± 1152 | −2703 ± 1169 | −2.41 |
| EB TIC 20072363 | 39/40, 0 controls | 3009 ± 15 | 1375 ± 44 | 308 ± 63 | 4.13 |
| EB TIC 29706981 | 49/49, 1 control | 3649 ± 45 | 2834 ± 62 | 1310 ± 86 | 5.42 |
| EB TIC 309658221 | 7/7, 0 controls | 22279 ± 38 | 20214 ± 90 | 10989 ± 211 | 4.14 |
| EB TIC 53847727 | 14/14, 0 controls | 1905 ± 13 | 360 ± 66 | −763 ± 105 | −0.10 |

Errors condition on an assumed fixed covariance, template and nuisance
model. They exclude period/epoch estimation, covariance hyperparameters,
contamination, nonstationarity, model misspecification, and discovery
selection. They are NOT calibrated sigma levels, FAP, or planet probability.
The first published planet has pooled evidence despite imperfect per-event
repeat, but the EB counterexample shows that even a large, robust seeming
pooled depth over controls is not sufficient. TOI-519 shows the converse:
pooling does not repair a mis-timed A ephemeris. Its propagated period-only
offset is +142.11 minutes at mid-B, while trial duration is ~49.83 minutes.

A release-safe completion of the current guard would persist the fixed
pooled diagnostic *alongside* per-event coverage, robust peak-vs-control
checks, independent morphology/catalogue classification, and coverage
status. Separate covered, insufficient, and discrepant; do not replace
required repeat with any fixed fraction chosen from these data. Where A
supports a timing covariance, propagate it with
Var(T_n)=Var(T0)+n²Var(P)+2nCov(T0,P), and report missing covariance as missing.
Do not optimize B epoch, period, noise parameters or phase after inspecting B.
If using split diagnostics, retain one physical event in at most one split;
exposure support, bin coverage and B temporal tails should be reported.

For overlapping profiles use the original, unmasked sequence. The existing
HunterJointTransitDiagnostic information for the secondary is the
weighted Schur-complement after projection on the dominant profile and
baseline; the OU routine similarly whitens all columns and rejects singular
templates by standardized Cholesky. With multiple overlapping planets,
retain the joint design (fixed A-derived epochs/durations), record loss of
rank as unidentifiable, and use the same frozen comparison/negative aliases.
An additive trapezoid does not model mutual planet occultation or stellar
limb darkening, so report sensitivity scenarios and do not claim a new
physical recovery. Existing LOCAL_BLOCK_OVERLAP.md shows that two-cadence
and 65% gates are not substitutes for projected template information:
a deliberately embedded 75-ppm component could retain 74.64–75.01 ppm
through four real-noise joint fits, but errors varied from 13.66–282.81 ppm
and the transfer experiment was not blind. RESIDUAL_SENSITIVITY.md directly
shows one actual covered L 98-59 d event lost under masking (4→3).
No unconditional FAP or new promotion mechanism is justified.

Run from common scratch root using the parent's pinned CorrectedEngine.kt
extract and Kotlin compiler:

    R=hunter-compare/app/src/main/java/com/synthesis/engine/xilon
    compare-out/bin/kotlinc/bin/kotlinc -include-runtime -d pooled.jar \
      compare-out/CorrectedEngine.kt hunter-pooled/Pooled.kt \
      "$R"/{HunterJointTransitDiagnostic,HunterCorrelatedTransitDiagnostic,HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
    java -Xmx610m -jar pooled.jar hunter-pooled/frozen.tsv > rerun.tsv
    cmp hunter-pooled/results.tsv rerun.tsv

Hash verification and chronological A/B disjointness are enforced in the
replay. Current archive inputs are in the original comparison and diagnosis
manifests. No Android execution, repository change, or FAP activation.
