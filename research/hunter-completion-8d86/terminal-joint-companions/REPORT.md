# Fixed A-only joint planetary templates explain much of an actual control alert

The previous actual-control attribution found that the sole phase-.75
control hit of the standard TOI-270 route (primary repeated 7/7 in B)
overlaps the independently predicted transit of the distinct 3.36-day
S97 TCE3. This development experiment fixes the full model before B
evaluation (PLAN SHA
58b1ace329ff8d9c9ac6d78702f98f297df1c1a39668dd0d0b9b6dfcfe505b0e).
It uses the original local A-only primary orbit, all four original
joint phase controls and the two other S97 official TCE2/TCE3
ephemerides. A TCE1 is the same primary orbital event and is not
duplicated as a nuisance template. No B-derived ephemeris, duration,
covariance hyperparameter or shape fitting is used.

The allowed fixed models are unchanged: reported white errors and
the two pre-existing reference OU covariance settings. The original
120-second exposure-integrated trapezoid profile (15% ingress/egress)
and existing Kotlin OU innovations/normal solver are used. Python
forms the exact singleton OU covariance factors and an independent
whitened QR fit. The original baseline joint B fit is reproduced
exactly within numerical tolerance. Models: baseline, add TCE2, add
TCE3, add both, all eight fixed ± one published uncertainty corners
for TCE3 with TCE2 nominal, then a distinct omitted-window fit of
both nominal companions. All amplitudes are signed; no B amplitude
is selected retrospectively to optimize a clock.

## Results on the original native 28,918-cadence B product

| Fixed covariance | Primary signed z baseline → both companions | Phase-.75 control z baseline → both | TCE3 companion depth (ppm), both |
|---|---:|---:|---:|
| white |39.160 → 39.512|1.663 → 0.863|1067.4|
| OU 400 ppm, .02 d |22.071 → 22.227|1.073 → 0.657|1005.6|
| OU 1000 ppm, .08 d |9.514 → 9.529|0.785 → 0.621|888.7|

Throughout all eight fixed TCE3 uncertainty corners the primary
remains strong (z ranges 39.477–39.534, 22.205–22.241,
9.526–9.531); the companion/control effects vary with the model.
The residual weighted sum of squares decreases for nested
both-companion versus baseline models, as expected. This is not a
calibrated significance test or evidence of improved population
sensitivity.

### Prediction without fitting the alert observations

The critical conditional check fits both companion amplitudes on
**28,871 B observations excluding all 47 original control-hit rows**.
The excluded rows are never used to fit the amplitudes. The fitted
ephemerides still come exclusively from A. The 3.36-day template
integral across the omitted window is 29.847079 exposure-weighted
rows (TCE2 integral 0). The previously measured original control
gate drop sum was 0.036486615 (sum of normalized relative flux drops).

| Fixed covariance | TCE3 predicted sum, no fit on alert rows | Conditional amplitude error on sum | Predicted/original gate drop |
|---|---:|---:|---:|
| white |0.031409915|0.002124268|86.09%|
| OU 400 ppm |0.029732112|0.003286212|81.49%|
| OU 1000 ppm |0.026356802|0.004957006|72.24%|

The sum of observed minus predicted flux over the omitted rows
changes from -0.036352, -0.035034, -0.030999 without companion
contribution to -0.004942, -0.005302, -0.004642 with that contribution
using the same previously fitted baseline and controls. TCE3 therefore
offers a quantitatively predictive explanation for most of the
actual control depression, even when its amplitude is estimated
without the alerted samples. This is stronger evidence than timing
overlap alone, but is not a proof of causal attribution: B is one
sector, its noise can be correlated with the training subset, the
held-out alert was selected retrospectively, the error is conditional
on fixed covariance/geometry, and the original gate uses a different
robust baseline. The residual is not passed through a relaxed gate.
No classification, promotion or FAP is changed.

The actual original Kotlin/JVM 2.0.21 target17 private generalized
solver and original exposure profiles are invoked without modifying
their source, contrasted with independent Python numerical fitting.
All predeclared 39 fits report their full signed results (including
all eight uncertainty corners and the three omitted-window fits).
The exact numerical parity receipt and raw input/output digest
are retained. No production modification, new photometry, protected
cohort, or local probability has been introduced.

**Implication:** a joint fixed-A model is now a defensible research
direction for separating multiple transits from control aliases.
Do not promote this posthoc single known system, remove controls,
or extrapolate these conditional gains to independent sensitivity.
Before any policy change, predeclare the complete joint scoring
rule and test it on independent suitable populations, comparing
terminal alarm rates and recovery. The parent's FAP/FPP/NFPP
scientific acceptance remains unmet.

Numerical reproduction passed: **39/39 fits, 846 numeric values, 261
exact template counts**; largest absolute discrepancy 9.95e-13
(including omitted-window prediction integrals). Independent Python
and Kotlin executions were each byte-identical on repeat. Output
SHA 54a4abf4a7842e41be13854a75f00068448917708d6c5b745df6a326891631c4;
Kotlin TSV SHA bb57748e17908466267c9901cf657463d56e7c9c90261a393a558c5cb5f9daea.
The binary input (not duplicated) is regenerated from exact B FITS by
evaluate.py with SHA 2245ff9e035e33ec8f096b94bb23c1cd3847826e4376805664484dc7147f6412.
