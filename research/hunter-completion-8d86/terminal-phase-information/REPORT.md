# Actual fixed-clock information and dependence of B-phase fit scores

This follows the observed coverage-comparability result. Extend only
the existing exact actual 140-route numerical evidence ledger with
conditional errors already conserved in the original Kotlin model fits
and verified grouped-model fits. The original integrator and ledger
are pinned; removing our additional error fields reproduces the
entire original JSON exactly. Exact route aliases checked and retained
in the original ledger: 420 route-model instances, 414 distinct
(target, pass, B product, binary64 clock, fixed model) specifications,
402 finite / 12 unestimable. Summaries use 134 finite unique clocks
per fixed model, not independent trials. No new fitting or photometry.

For fixed conditional covariance, let s0 and sc be the errors on the
simultaneously fitted primary and control depths and sd the error on
their difference. The covariance is (s0²+sc²-sd²)/2. Therefore

corr(primary, control) = cov/(s0 sc)
corr(primary, primary-control) = (s0²-cov)/(s0 sd).

Two algebraically equivalent normalized evaluations checked for all
1,608 primary/control pairs. Both error and contrast estimates depend
on the same photometry; they must never be treated as independent
probabilities. The observed primary/control coefficient correlation is
often small, but the primary versus primary-minus-control correlation
is not.

| Fixed reference model | primary error ppm median | range ppm | control/primary error range | primary vs contrast correlation median |
|---|---:|---:|---:|---:|
| white | 73.359 | 30.665–382.694 | 0.465–3.847 | 0.6855 |
| OU .0004/.02 d | 105.954 | 40.100–448.497 | 0.500–3.158 | 0.6912 |
| OU .001/.08 d | 163.938 | 48.397–715.696 | 0.453–2.241 | 0.7050 |

Under the *fixed assumed model and exact fixed clock only*, a true
depth d gives nominal expected signed score d/s0 if the model is
correct. Median per-route design values:

| depth ppm | white | OU .0004/.02 d | OU .001/.08 d |
|---:|---:|---:|---:|
| 50 | 0.682 | 0.472 | 0.305 |
| 80 | 1.091 | 0.755 | 0.488 |
| 120 | 1.636 | 1.133 | 0.732 |
| 300 | 4.090 | 2.832 | 1.830 |
| 800 | 10.905 | 7.552 | 4.880 |

These are hypothetical conditional information calculations on the
actual observed route geometries, not observed injected recoveries,
detection significance, calibrated p-values, sensitivities or
probabilities. The OU parameters are three already fixed reference
settings, not a validated per-star noise model. No recommendation to
choose one after seeing results. Model error and adaptive selection
still matter. The 12 unestimable models are not assigned zero.
The result concretely locates weak-signal difficulty even under
known clocks, and confirms that a phase control and the primary
minus control cannot serve as independent evidence. The conditional
error normalization can address differing observations given a
correct covariance, but does not establish a null law or justify
relaxing any existing gate.

No scientific calibration, no certified independent nulls, and no
equal-FAR hybrid superiority shown. Exact two executions identical,
existing source and protected-population restrictions unchanged.
