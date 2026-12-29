# Discovery-only OU calibration and fully overlapping injection diagnostic

Research-only extension on `5035cfa`; no routing, threshold, detector, notification, or FAP change.

[Foreman-Mackey et al.](https://arxiv.org/abs/1703.09710) and [Gordon et al.](https://arxiv.org/abs/2007.05799) give the wider GP framework. This control uses only its simplest stationary exponential covariance, (C_{ij}=a^2 e^{-|t_i-t_j|/τ}+δ_{ij}/w_i). Scalar innovations across actual time gaps whiten the response and each regression column identically; they accumulate ∑log(front innovation variance) for the covariance determinant. For selection, the profiled deviance is (r^T C^{-1}r+\log|C|), omitting the same additive constant for all models on the same cadences. Intercept and linear slope are nuisance terms profiled separately per model and sector. Three irregular/heteroscedastic controls are checked against dense NumPy Cholesky/least squares, including white-only. This is not a full SPOC TPS whitening implementation or a calibrated FAP.

1. Select the kernel by minimum profiled deviance in sector A only, on production detrended PDCSAP after excluding the frozen primary transit and its shoulders. Include white-only, plus a fixed grid of 7 amplitudes (100–4,000 ppm) × 5 constants (0.002–0.25 d).
2. In independent later B, assess selected-vs-white deviance on identical B cadences away from frozen templates and controls, without optimizing the hyperparameters. Refit only local nuisance level/slope; this is a B-sector model-comparison score, not a fully posterior-predictive likelihood.
3. For each B template, whiten simultaneous primary/secondary transit profiles and local trend along with flux. Confirm fully embedded support by count and reject identical columns as singular. Inject 75 ppm into authentic B PDCSAP before local app detrending, not before the upstream pixel/SPOC pipeline. Compare unmodified, injected, and wrong-phase before and after injection. No holdout-based selection of kernel, template, or thresholds.

| Target | A / B | Selected scale | Δdeviance A | Δdeviance B | Fully embedded secondary support; after mask |
|---|---|---|---:|---:|---|
| TOI-4860 | 90 / 91 | 2,000 ppm / 0.08 d | +38.91 | −23.90 | 71; 0 |
| TIC 46432937 | 107 / 108 | 100 ppm / 0.25 d | +0.21 | +2.35 | 106; 0 |

Positive means improvement relative to white. One trained kernel makes the holdout worse; the other shows only a small numerical gain, with its timescale at the grid boundary and no confidence statement. On eight paired fixed-template fits (not independent trials), a synthetic 75-ppm increment transfers as 71.37–74.70 ppm; wrong-phase changes stay within 2.71 ppm. But absolute null/control fits can be hundreds to thousands of ppm, and the assumed-kernel conditional errors are 322–2,467 ppm. Thus the results do not demonstrate sensitivity below 100 ppm or justify production activation. A linear additive template is not an occultation model for intersecting projected disks; injected decrements don't capture limb-darkening, spot crossings, or upstream instrumental filtering. Wider held-out validation and proper primary-shape uncertainty modeling remain open.

Reproduce from repository root with:

    python3 repair_audit/planet_hunter/replay-overlap.py /tmp/gls-fits --calibrated --kotlinc /path/to/kotlinc

This uses four SHA-pinned archived TESS SPOC FITS, the real Kotlin FITS/BLS numerical path and the same paired sector identities as the existing fixed-kernel diagnostic. The standalone audit entry point, not Android Hunter UI, was executed. No new planet detection or probability claimed.
