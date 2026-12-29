# Correlated-noise and overlapping-transit diagnostic

For fixed transit templates, a Gaussian exponential covariance plus per-row
photometric variance is modeled as an Ornstein–Uhlenbeck state-space process.
The same innovations whiten the measured flux, intercept, linear trend and
two exposure-integrated templates. Weighted least squares then fits all four
columns simultaneously, with no removal of overlapping exposures or
separate trend subtraction at this stage. The input remains SPOC PDCSAP after
the application's standard numerical detrending (native-cadence experimental
mode). This linear stage does not reverse any prior instrumental processing.

The fixed Gaussian-kernel scales are sensitivity scenarios, not measurements
or detections: white-only; correlated amplitude 400 ppm with time constant
0.02 d; correlated amplitude 1,000 ppm with time constant 0.08 d.
They are **not selected** from the holdout flux. The conditional error on a
coefficient is computed only within that model, not a significance or FAP.
A constant amount of state suffices per sample for these fixed four columns.
Identical templates are refused as singular. An independent dense covariance
solve agrees across irregular time gaps, including the conditional error.

## Real data before local detrending, synthetic signal

Replayed TOI‑4860 (real S90 discovery → S91 holdout) and TIC 46432937
(real S107 → S108). The adjacent observation sets are separate. The later
sectors' standard 120 s FITS are pinned by SHA. Freeze the dominant discovery
result, the synthetic template hypotheses, and the shifted control before
using B flux. Inject a 75 ppm decrement into observed PDCSAP on B *before*
the local detrending and compare to the unmodified B in all three covariance
scenarios. This is not a pixel-level injection before SPOC.

On all 12 paired diagnostic controls, subtracting the unmodified fit from
the synthetic-injection fit yielded approximately **71.37–74.70 ppm**. This
measures local transfer of an injected *known* template, not the ability
to discover it or a count of 12 independent experiments. The assumed-model
conditional errors were approximately **322–2,367 ppm**. Unmodified and
shifted fits often exceeded the injected depth by much more. These outcomes
explicitly **do not validate sensitivity below 100 ppm**, nor do they
certify any of the fixed noise models. No operational thresholds are changed.

    python3 repair_audit/planet_hunter/replay-overlap.py /tmp/gls-fits --correlated --kotlinc /path/to/kotlinc

From the literature: [Pont et al.](https://doi.org/10.1111/j.1365-2966.2006.11012.x)
show why correlated fluctuations cannot be counted as independent cadences;
[Foreman-Mackey et al.](https://arxiv.org/abs/1703.09710) demonstrate scalable
kernels richer than a single exponential; [Christiansen et al.](https://arxiv.org/abs/1303.0255)
validate pipeline transfer by injection before processing. A transit-preserving
instrumental model needs pixel- or SAP-stage injections, real holdout
coverage and tests for overfitting. Robust time-window detrending such as
[Wōtan](https://arxiv.org/abs/1906.00966), or a baseline with co-trending basis
vectors fit outside fixed transit windows, should be compared against the
same predeclared injections, not retrospectively chosen for favorable fits.
