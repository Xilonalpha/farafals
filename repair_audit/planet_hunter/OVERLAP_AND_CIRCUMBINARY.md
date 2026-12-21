# Held-out overlapping-transit and circumbinary timing diagnostics

No change to the production alert, FAP, or residual admission thresholds.

## Real photometry with synthetic small signals

A blind single-planet BLS fit in sector A identifies the dominant signal of
TOI-4860 b (S90→91) and TIC 46432937 b (S107→108). The four original
official MAST FITS and SHA-256 values are pinned by the replay. On the
separate B sector, fixed templates model the dominant and an artificial
secondary transit simultaneously. Weighted centered sufficient statistics
take one pass with constant storage; collinear templates cannot produce a
valid secondary depth. Model the artificial decrement as additive in
detrended flux, with an exposure-integrated trapezoid. This is a linear
engineering diagnostic, not a limb-darkened or photodynamical retrieval.

Three predeclared configurations: secondary wholly inside alternating
dominant windows, partially overlapping, and a drifting control. The strong
ephemeris and durations are not optimized using weak B residuals. Use an
unmodified B baseline and a shifted-window control. Depth injections
40/75/95 ppm occur **after** detrending; the same authentic pixels/noise,
epochs and error bars are shared, so the 18 injections are not independent.
The union of opaque disk shadows or changes in detector calibration are not
simulated here.

- In both wholly embedded cases, deleting the dominant windows removes all
  secondary-template support. This produces **no identifiable masked
  measurement**, not a negative result. The joint fit retains support.
- Subtracting the unmodified fitted depth recovers the *deliberately added*
  increment numerically as expected for linear least squares. The absolute
  unmodified secondary estimates already shift by hundreds of ppm and, near
  ingress, by tens of thousands due to known-signal template mismatch.
  Therefore the data and model **do not validate sensitivity below 100 ppm**,
  even at a known timing. The 18 responses cannot justify a lower FAP or
  thresholds. For the nonoverlap control, the retained information is almost
  unchanged.

    python3 repair_audit/planet_hunter/replay-overlap.py /tmp/hfit --kotlinc /path/to/kotlinc

## Real Kepler-47 transit timing comparison

[Orosz et al. (2019), Table 2](https://arxiv.org/pdf/1904.07255#page=43)
gave published measured transit times and best-fitting photodynamical model
times. Input source PDF SHA-256
`bf0eb67e192c92ec3c55a5175b1e91896df1292d747a80f7c7b3bbd534897f04`.
The accompanying TSV transcribes the **34 numeric measured rows** only
(24 inner, 6 middle, 4 outer). Gaps, blended rows without measured time,
and report-only forward model times are not substituted for observations.
Times are BJD − 2,455,000; uncertainty is minutes and duration is hours.
Fit a constant ephemeris on early measured cycles only, weighting by the
published timing-error scale; assign the late cycles exactly as published.

| Planet | Late windows missed by linear ephemeris | Linear late timing RMS | Published model late timing RMS |
|---|---:|---:|---:|
| Kepler-47 b | 10/12 | 19.66 h | 0.60 h |
| Kepler-47 d | 3/3 | 4.57 h | 0.06 h |
| Kepler-47 c | 2/2 | 79.73 h | 0.12 h |

A miss means center error greater than half the reported measured duration.
The official physical predictions satisfy that measure on every late event,
but their authors could fit **all observations**, so their residuals are an
in-sample descriptive reference, not a held-out test of our detector. The
constant-period failure despite long coverage supports the need for
a physically suitable circumbinary template such as
[QATS-EB](https://academic.oup.com/mnras/article/490/1/1313/5572481) or
[STANLEY](https://arxiv.org/abs/2101.03186), not extending periodic BLS
to eclipsing binaries. Those searches are not yet integrated or validated.

    kotlinc repair_audit/planet_hunter/CircumbinaryTimingReplay.kt -include-runtime -d /tmp/cbp.jar
    java -jar /tmp/cbp.jar repair_audit/planet_hunter/kepler47-2019-transits.tsv

The frozen early-only linear baseline now also propagates weighted-fit
parameter covariance from the published early timing-error scales. With
weights in min⁻² and the fit centered at the weighted mean early cycle,
the two linear parameter variances are `1/sum(w)` and
`1/sum(w*(cycle-mean)^2)`; the centered covariance term is zero. Prediction
centers and their parameter standard errors are fixed before evaluating the
late times. A descriptive late residual check compares each time to the
center using the quadrature sum of that parameter error and the published
late timing error. No center is recentered on any late measurement.

These are measurement-error-only numbers for the deliberately inadequate
constant-period model, not calibrated coverage intervals for circumbinary
dynamics and not FAP. The true TTVs need a physical transit binary model.
The source supplies an all-data best-fit physical reference and measured
transit epochs, but not a posterior restricted to the early training epochs.
This audit therefore gives no independent uncertainty claim for that published
photodynamical model and does not activate a production detector.
