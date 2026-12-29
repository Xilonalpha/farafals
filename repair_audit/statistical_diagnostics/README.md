# Statistical diagnostics audit, SCI-1139–1145

Baseline: `841f28daf841555c5d5cb6894284a30719ddb908`.

- **SCI-1139/1140:** weighted least squares and the signed covariance of
  epoch and period agree with independent rational normal equations for
  unequal timing errors and nonuniform epochs. Forecast error uses the
  weighted pivot to avoid subtracting two large nearly equal terms.
  It is conditional on the supplied independent timing errors and the
  linear ephemeris, not a TTV or correlated-error model.
- **SCI-1141/1142:** the previous likelihood-based BIC proxy used a hard-coded
  difference of four parameters. The diagnostic now needs both fitted
  counts, a common observation count, and a supplied chi-square difference
  under identical observations and common known independent Gaussian
  measurement errors. Quantities are conditional on that comparison;
  an equal-prior weight is not a planet probability. This API cannot
  independently authenticate the caller's supplied likelihood/observation
  equivalence. There are currently no production matched fits satisfying
  these inputs, so TFOP-style exports withhold the proxy. The export no
  longer renames reduced chi-square as a depth-consistency measurement or
  presents screening SNR with a Gaussian significance label.
- **SCI-1143/1144:** the one-sided standard-normal Šidák diagnostic requires
  a deliberately supplied null statistic and independent trial count.
  A measured screening SNR or an arbitrary BLS grid size alone cannot
  activate it. The calculation uses an erf series only where subtraction
  is well conditioned, and a continued fraction for the upper tail.
  Independent mpmath checks cover 954 combinations through 40 sigma,
  including the branch boundary and floating-point subnormals. The
  aggregate is formed from logarithms even when the single-trial tail
  rounds to zero. If the aggregate also underflows, it is unavailable,
  not a false numeric zero or calibrated BLS FAP.
- **SCI-1145 / physical errors:** no radius uncertainty without stellar
  error information. Carter depth/timing errors now require an explicitly
  justified integrated white-noise Q, not a screening SNR. The timing
  formula uses the midpoint-to-midpoint duration T = T14 − ingress duration.
  A measured ingress fraction is needed; assuming a layout or cadence is
  insufficient. The report's depth error becomes unavailable when only
  screening SNR exists. No new posterior interval or calibrated FAP is
  introduced.

Primary references: [Schwarz (1978)](https://doi.org/10.1214/aos/1176344136),
[Carter et al. (2008)](https://doi.org/10.1086/592321),
[NIST DLMF error-function series](https://dlmf.nist.gov/7.6),
[NIST DLMF continued fractions](https://dlmf.nist.gov/7.9).

Reproduce oracle offline with Python and `mpmath==1.3.0`:
`python3 repair_audit/statistical_diagnostics/reference.py` (TSV on stdout and
rational WLS reference on stderr). Run `StatisticalDiagnosticsAuditTest`,
`AgencyReportFapRegressionTest`, and the complete JVM suite. The sampled
numerical accuracy is not a uniform mathematical error bound, live
observational calibration, or a claim that the transit model is correct.
