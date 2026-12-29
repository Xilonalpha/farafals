# Astrophysics constants and model domain review

Baseline: edd12a0b6eef045e3efe27dc95f6eab1aae87701.

| Component | Check and scope |
|---|---|
| IAU nominal scales | Solar Teff (5772 K), equatorial radii and nominal GM agree with [IAU Resolution B3](https://arxiv.org/abs/1510.07674). The kg mass values are approximate, not exact nominal conversions. Kepler two-body uses the sum of GM, the exact AU and a day of 86400 s. |
| Transit radius | Rp/Rstar ≈ sqrt(depth) uses an undiluted uniform stellar disk, not a grazing or limb-darkened transit fit; the formula was not changed. |
| Equilibrium temperature | Circular, full heat redistribution, unit thermal emissivity and an explicit Bond albedo; no internal heating, greenhouse model or surface temperature. Original implementation and default albedo are unchanged. |
| HZ classification | [Kopparapu et al. 2014, Table 1](https://doi.org/10.1088/2041-8205/787/2/L29): the single-star 1-M⊕ reference is not habitability inference. Preserve the 2600–7200 K domain, the 5780 K polynomial zero point (not the IAU nominal solar effective temperature) and coefficient sets. Now both orbital and flux methods distinguish UNKNOWN from OUTSIDE_HZ, including impossible or missing orbital geometry. The legacy Boolean exposes only whether IN_HZ was obtained; callers that display outside/unknown must use the tri-state API. |
| Similarity | [Schulze-Makuch et al. 2011](https://doi.org/10.1089/ast.2010.0592) four-input ESI assumes surface temperature, never substitute Teq. The separate two-input radius/Teq score remains a modified descriptive index, not standard ESI or a probability. |
| Mass from radius | [Chen & Kipping 2017](https://doi.org/10.3847/1538-4357/834/1/17) is the source of the approximate screening branches, not an RV/TTV detection or implemented Forecaster posterior. No unique Jovian inversion or calibrated uncertainty is returned. The old adjacent comment incorrectly implied a numerical continuation and bounds. |
| Planck | Existing B_lambda uses radiance per metre, not per Hz, with logarithmic overflow protection; no algorithm change. |
| Student t | [NIST DLMF §8.17](https://dlmf.nist.gov/8.17) regularized incomplete beta and [§5.11](https://dlmf.nist.gov/5.11) log-Gamma asymptotics. Avoid premature squaring of t, roundoff from 1−x near zero, and subtracting two large nearly equal log-Gammas. For df=1 use the Cauchy tail directly. Failed continued-fraction convergence returns unavailable/NaN, not a guessed value. This does not turn a nominal t statistic into calibrated transit FAP, a multiple-testing adjustment or an autocorrelated-noise model. |

Focused tests: compile AstrophysicsConstants.kt and AstrophysicsNumericalDomainTest.kt using Kotlin 2.2.21 with JUnit 4.13.2 and Hamcrest 1.3, then JUnitCore com.synthesis.AstrophysicsNumericalDomainTest. All 4 tests passed. A standalone sweep of 14 degrees-of-freedom values (1, 2, 3, 7, 10, 15, 32, 63, 64, 100, 1000, 100000, 10000000 and Int.MAX_VALUE) × 151 log-uniform |t| values from 10^-12 to 10^3 gave 2,114 finite values; against 2*scipy.stats.t.sf, max relative difference was 9.44e-8 for 2,055 reference values above 1e-250. Unit controls separately cover the representable Cauchy tail at t=10^200 and t near zero. No Android/Gradle app-wide results are asserted here.

Independent provenance checks and use of UNKNOWN across all UI/export callers are outside this constants-only patch. In particular older Boolean fields in XILON, TTV, MultiSectorHarmonicStitcher and Pure TIC do not on their own distinguish missing geometry and outside HZ.
