# Actual official SPOC bootstrap distributions: tail heterogeneity

Retrospective descriptive audit of all eight previously bound public
SPOC TCE records from the four exact original DV XML files in cdfbc30e.
No new target or photometry has been retrieved. The exact event/TIC/
sector identity is already established; the script rechecks the
original XML SHA-256 and event identity before extracting its
bootstrap histogram. All 7,912 histogram bin weights are finite,
nonnegative, correctly paired with increasing bin centers. Their
stored sums differ from unity by at most 7.371e-9; normalized sums
are used only for the descriptive calculations.

NASA's TESS Science Data Products Description Document defines the
histogram as bootstrap MES values and occurrence weights and the
event-specific threshold as the same false alarm probability as
the nominal transit-detection threshold under the standard normal.
Seader et al. (2015 Appendix A) describe the conditional SES/D
construction and explain why nonstationarity or systematics can
change the tail for different durations, periods and epochs.
The Kepler DV description (Twicken et al. 2018 §3.5) explains that
the official diagnostic is associated with each individual TCE's
pulse duration and the null SES sequence, not a probability for a
different detection engine.

## Numerical evidence

The directly weighted stored bin-center means lie between -0.07375
and 0.11597, standard deviations 0.94344–1.00413, skewness
0.00123–0.03364, excess kurtosis 0.03725–0.12494. Despite these
apparently near-normal central moments, the normalized **stored
histogram mass at centers >= 7.1** differs by over 5,800-fold:

| TIC / sector / TCE | official event-specific bootstrap threshold | stored histogram mass at centers >=7.1 (SPOC only) |
|---|---:|---:|
|231717326 /97/1|8.686997|9.2386152e-10|
|259377017 /97/1|6.9035997|2.6352083e-13|
|259377017 /97/2|7.182606|1.6069765e-12|
|259377017 /97/3|6.8287153|1.5881330e-13|
|231717326 /98/1|7.504548|1.3104766e-11|
|259377017 /98/1|7.9295015|7.5118480e-11|
|259377017 /98/2|8.336032|5.1917362e-10|
|259377017 /98/3|7.5910764|1.7067399e-11|

The ratio of the maximum to minimum stored mass is 5,817.28.
Relative to the mathematical standard-normal upper tail at 7.1,
the ratios range 0.25460–1,481.06. These are integrals of the
**stored official distribution at reported bin centers**, not
event-independent or target-level false-alarm probabilities.
The result also stores lower/upper geometric bin-edge ambiguity
totals to avoid presenting a discrete boundary as an exact
interpolated tail; they are not uncertainty/confidence intervals.

For all eight events the directly calculated bin-center moments
differ from the XML's separate reported mesMean/mesStd fields
(mean differences +0.16882 to +1.62333; SD differences -0.44283 to
-0.04560). The archived quantities must therefore not be treated
as numerically interchangeable. This discrepancy is recorded
without attributing it to a particular unverified internal
SPOC processing stage. Six observed MAXMES values exceed their
stored positive histogram support. Two official significance
fields are numeric zero; a zero stored/extrapolated value is
not proof that the underlying probability is exactly zero.
The original reported significance strings are retained for
provenance and never transferred.

## Consequence for SINTESYS

These exact real official distributions demonstrate why even a
nearly standard-normal central noise diagnostic is insufficient
for calibrating the far tail of a different autonomous engine.
The whole adaptive search, transit duration/coverage and joint
noise must be represented by the actual Hunter terminal null law.
The preceding same-route rank comparator can account for the
selection mathematically only conditional on that certified law.
No statistical independence of these eight event distributions
is asserted. They are the same two public observed stars with
multiple events and sectors, not eight independent controls.
No change to the user's frozen 97.5% criterion is proposed.

Two runs were byte-identical. No additional downloads, FITS
photometry, protected access, adaptive search or production changes.
FAP/FPP/NFPP in Hunter remain unavailable; no official value is
copied into them.

Primary sources:
- https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/active-missions/tess/_documents/EXP-TESS-ARC-ICD-TM-0014-Rev-F.pdf
- https://arxiv.org/abs/1501.03586 (Seader et al., Appendix A)
- https://arxiv.org/abs/1803.04526 (Twicken et al., §3.5)
- https://github.com/Xilonalpha/farafals/commit/cdfbc30e6899f1b6f87e3268b033a6508ac44b4c
