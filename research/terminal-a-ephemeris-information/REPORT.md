# A-only conditional local ephemeris information versus separated A-clock nominations

This applies the numerical Fisher/Jacobian approach to the six existing clock nominations of the previous fixed-clock transfer experiment (122e8e5). See Carter et al. (2008), https://arxiv.org/abs/0805.0238, for transit-parameter covariance motivation. Our calculation uses the actual finite-exposure trapezoid, grouped observation operator and previously fixed conditional noise models, not the paper's analytic idealizations.

The input includes only A timestamps, reported A errors, previously measured A-only primary depths, original A-sealed clocks and B native timestamps. **No B flux or B flux uncertainties are present in this input.** No new clock is selected or refitted. Each clock is reparameterized around its integer cycle nearest the middle of A support. Central derivatives of the transit profile with respect to period, pivot epoch and duration use exposure/16 (period step scaled by maximum absolute A cycle), then half this step. The expected local information profiles out baseline intercept, slope and depth, using the exact grouped covariance operator and three prior fixed models. Invert the projected derivative Gram matrix, and for each nominal cycle sampled in B propagate full covariance via var(t_n)=var(T_p)+2n cov(P,T_p)+n² var(P). This conditional variance is not an empirically validated confidence interval or posterior. It omits search selection, global aliases, nonstationarity, model mismatch, TTV, and uncertainty in covariance and contamination. A non-optimal nominated clock can have a very narrow local information approximation.

36 Kotlin runs and independent Python analytic-profile/QR/SVD calculations agree to maximum 2.30e-11 minutes in propagated timing scale; maximal relative covariance element difference 9.14e-10. Half-step vs full-step maximum relative change of maximum B timing scale 0.000611. All original clocks retained.

| Clock ordinal | B maximum conditional timing scale (white / OU400 / OU1000) min |
|---|---:|
| 41 | 0.961 / 1.200 / 1.653 |
| 42 | 1.101 / 1.380 / 2.000 |
| 68 | 0.910 / 1.120 / 1.528 |
| 70 | 2.961 / 3.643 / 4.646 |
| 137 | 2.891 / 3.571 / 4.646 |
| 139 | 2.744 / 3.277 / 3.877 |

The previous A-only clocks differed by up to 107.171 min during B for pair41/42 and 34.409 min for pair70/139. These exceed the sum of their largest conditional local timing scales (3.653 and 8.523 min respectively). This is a geometric comparison under the fixed model, not a significance test. It demonstrates that local parameter covariance alone cannot represent competing search-clock uncertainty; even the very small formal uncertainty around an individual nomination does not certify the clock. A useful future method must account for multiple A-selected hypotheses and their complete search/selections with an independently calibrated null, not widen B windows arbitrarily or choose the B-best hypothesis.

No B search, no thresholds relaxed, no automatic promotion, no independent validation or FAP/FPP/NFPP. Reproduce prepare.py, compile RunInformation.kt with original Kotlin reference sources, run fisher.jar INPUT.bin and verify.py single BLAS thread. All evidence is from existing public regression inputs; no protected data or observations downloaded.
