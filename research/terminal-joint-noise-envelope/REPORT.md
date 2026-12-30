# Common-depth pooling under unknown cross-sector covariance

This bounded experiment uses every one of the previously verified 297 same-route primary-only A/B conditional model instances (294 distinct geometry/model inputs), including rejected or partially unestimable joint-phase routes; no fitting or search, selection, threshold or source changes. The A-only clock and the fixed B evaluation are preserved exactly. The source rows and units are pinned in PLAN.json. The three noise models are the prior white and two fixed OU references, not estimates of actual between-sector covariance. [Kepler DV](https://ntrs.nasa.gov/citations/20180001990) and the original TPS framework combine event correlation/norm terms after whitening; neither model licenses assuming our A/B conditional errors are independent or treating a conditional z as a calibrated FAP.

Let the two signed depth fits be d_A,d_B with conditional standard deviations s_A,s_B>0 and z_A=d_A/s_A, z_B=d_B/s_B. Put u=1/s_A and v=1/s_B. If a common physical depth and the reported marginal variances are appropriate (neither is validated here), the fixed inverse-variance weighted mean has depth (u²d_A+v²d_B)/(u²+v²). Its variance under an arbitrary correlation rho of the two depth estimates is (u²+v²+2 rho u v)/(u²+v²)². Hence its conditional standardized signed contrast is

    Z(rho) = (u z_A + v z_B) / sqrt(u² + v² + 2 rho u v).

For a positive numerator and best positive component M=max(0,z_A,z_B), improvement over M occurs iff

    rho < rho* = ((u z_A + v z_B)²/M² - u² - v²)/(2 u v),

provided the denominator is positive. The marginal uncertainties alone permit rho=+1 by Cauchy–Schwarz. This is the worst-case variance for these positive weights and gives Z(1)=(u z_A+v z_B)/(u+v), a convex combination that **cannot strictly exceed M**. For any positive fixed weights the same argument applies, so there is no guaranteed strict pooled improvement from unknown correlation alone. This is a conservative conditional evidence envelope; one may not adopt rho=1 as the actual covariance, choose the best measured sector post hoc, or replace independent B evidence with this pooled number. The displayed fractional rho cutpoints are descriptive sensitivity coordinates, not thresholds. Neither Gaussianity nor exchangeability is asserted.

Kotlin/JVM 2.0.21 runs the numerical implementation on all paired fixed-fit values. Independent Python Fraction arithmetic checks all 594 strict comparison predicates exactly; a 60-digit decimal oracle verifies numeric values, maximum scaled difference 6.66e-16. Two Kotlin outputs and two audit outputs are byte-identical. Input is reconstructed from exact existing results, no new FITS, photometry, monitoring or protected data.

| Distinct model instances | Count | A and B depth positive | Independently standardized pool exceeds best component | Pooled statistic below A alone | Worst-case pool exceeds best component |
|---|---:|---:|---:|---:|---:|
| White reference | 98 | 73 | 38 | 60 | 0 |
| OU400 ppm/.02d | 98 | 70 | 35 | 63 | 0 |
| OU1000 ppm/.08d | 98 | 60 | 24 | 74 | 0 |
| Combined descriptive | 294 | 203 | 97 | 197 | 0 |

Among the 97 conditional rho=0 gains, 22 require rho<0.25 or less, 50 require rho<0.5 or less, 77 require rho<0.75 or less, 87 require rho<0.9 or less. All 294 pooled numerators are positive, even the **91 instances with opposite-sign A and B depths**. Thus a positive pooled result can completely conceal a negative independent B measurement. Among the original 12 repeat-and-morphology-pass route/model instances, 10 show a conditional independence-assumed improvement, none a worst-case guaranteed improvement. These are repeated related models/clock routes on two existing public regression stars, not 294 or 12 independent planets, and the best measured component is only a comparison benchmark.

The prior A/B independent validation remains authoritative; common-depth model adequacy, cross-sector covariance, the complete selected-family null distribution and equal-false-alarm sensitivity are not established. No FAP/FPP/NFPP, no activation of new scoring, no change to Hunter code or production. Reproduce prepare.py, compile Envelope.kt, run the JAR on INPUT.tsv and run verify.py. No actual correlation inferred from the theoretical envelope.
