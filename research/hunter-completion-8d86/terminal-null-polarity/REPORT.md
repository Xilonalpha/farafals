# Observed joint polarity diagnostic for a synchronized null generator

The scientific question is whether simply reversing the sign of
photometric residuals can be defended as an interchangeable null
generator. A synchronized sign reversal of both targets preserves
their covariance exactly, but preserving covariance is insufficient to
preserve the joint distribution of one-sided extreme statistics.
The predeclared diagnostic uses all 4,933 already archived unique
paired control-window masks from two public regression light curves,
with their same-detector peer scores and existing A-only known-clock
masks, irrespective of the recorded gate outcome. There is no new
photometry, fitting, source selection, survey or provider request.
Two directions have 645 and 4,288 masks. These are overlapping,
dependent windows selected by the original A orbital routes, not
independent null samples.

The conditional white z values are the original signed nominal
photon-error contrasts, not calibrated Gaussian deviates; do not
interpret the descriptive absolute levels 1, 2, 3, 5 as promotion
thresholds or probabilities. For each column and direction, compare
inclusive positive and negative survival counts at all exact observed
nonzero absolute scores. Report joint tail counts for the same window,
not marginal products. Independent exact Python loops and NumPy sorted
survival and Boolean counts match; two outputs are byte-identical.

| Pooled (descriptive) | target z >= 3 / <= -3 | peer >= 3 / <= -3 | both >= 3 / both <= -3 | both >= 5 / both <= -5 |
|---|---:|---:|---:|---:|
| PDCSAP | 41 / 34 | 22 / 22 | 0 / 2 | 0 / 2 |
| SAP | 63 / 43 | 35 / 25 | 3 / 2 | 1 / 1 |

In PDCSAP the peer marginal counts at |z|=3 are exactly equal yet
the actual joint extreme counts differ. At |z|=5 the same two
negative joint windows remain (nested thresholds, not independent
events). They are both in the 645-mask direction. The maximum absolute
difference between empirical positive and negative survival curves is
3.284% of pooled target masks for PDCSAP and 3.406% for SAP; the
target direction-specific maxima are 7.287%, 4.688% (PDCSAP) and
8.062%, 4.571% (SAP). These are empirical proportions of reused windows,
not calibrated false-alarm probabilities and not significance tests.

Consequently covariance preservation and even equal marginal extreme
counts do not establish preservation of the observed joint one-sided
tail. Unknown real signals, finite sampling, uneven window geometry
and overlap could contribute; these data are not certified nulls and
the diagnostic does not reject a rigorously specified symmetry model
on an independent null population. Do not treat sign-inversion
synthetic controls as independent real controls or activate a local
FAP. The full terminal statistic, independent qualified null
population and equal-FAR sensitivity still require scientific evidence.
No thresholds, protected populations, production, APK or probabilities
changed.
