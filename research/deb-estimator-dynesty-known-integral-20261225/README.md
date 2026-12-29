# Bounded modern nested sampling on known synthetic integrals (2026-12-25)

**Research only. No astronomical observations, protected identities, external astronomical providers, DEB physics, Android, APK, or production changes.** This is an estimator-comparison stage preceding any physical DEB evaluation, not FPP/NFPP calibration.

## Reproducibility

- `benchmark.py`: exact source executed, using Python 3.12.16, NumPy 2.3.5, SciPy 1.17.0, single BLAS thread, two fork workers with isolated per-run CPU and peak RSS. The original verified wheel is loaded through standard Python zipimport and distribution metadata in an anonymous Linux memory file; the script does not patch its contents or install packages.
- `PREREGISTRATION.md`: prospective evaluation design recorded before any likelihood call.
- `results.json`: all 36 run records and three per-fixture summaries from stdout; `run.log`: full stdout/stderr (hard-cap tracebacks are expected and contain synthetic unit-cube coordinates only).
- `SHA256SUMS.txt`: SHA-256 for the five payload files. The raw log and JSON preserve censored records with null logZ.

Run exactly on Linux with compatible pinned dependencies:

```sh
sha256sum -c SHA256SUMS.txt
OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1 PYTHONDONTWRITEBYTECODE=1 python -B benchmark.py
```

The benchmark fetches only the pinned public PyPI wheel. It verifies the complete byte hash, exact length, every hashed wheel RECORD member, and metadata version before importing. No additional downloads or substituted samplers. A rerun has stochastic inputs fixed but may differ in performance timing and numerical results due to environment differences.

Upstream: [dynesty 3.2.0 API](https://dynesty.readthedocs.io/en/v3.2.0/api.html), [official release](https://github.com/joshspeagle/dynesty/releases/tag/v3.2.0), [sampler source](https://github.com/joshspeagle/dynesty/blob/v3.2.0/py/dynesty/sampler.py), [CHANGELOG](https://github.com/joshspeagle/dynesty/blob/v3.2.0/CHANGELOG.md). MIT license ([upstream license](https://github.com/joshspeagle/dynesty/blob/v3.2.0/LICENSE)); attribution: [Speagle 2020](https://doi.org/10.1093/mnras/staa278), [Koposov et al. implementation](https://doi.org/10.5281/zenodo.3348367), [Skilling 2006](https://doi.org/10.1214/06-BA127), [likelihood plateaus](https://arxiv.org/abs/2005.08602).

Exact official [PyPI distribution](https://pypi.org/project/dynesty/3.2.0/#files), universal wheel `dynesty-3.2.0-py3-none-any.whl`, 110,847 bytes, SHA-256 `ff7d1e13d07c86d82a98bb3f3415cc593f32e6b9eada0bbb27c8fe6e7339311b`; 15/15 hashed RECORD entries verified (one RECORD entry itself unhashed), version 3.2.0 confirmed by Python distribution metadata and package. No PyPI release provenance attestation; verification is byte/record integrity against official listed checksum, not signed build attestation.

## Frozen fixtures and independence

The three likelihood functions are mathematically identical to the preceding comparison: the exact same centers, widths, amplitudes, unit cube and hard support; the exact same analytic truncated Gaussian integral formula and printed values. The scalar evaluator uses NumPy logaddexp reduction for the two-component mixture, equivalent mathematically to SciPy logsumexp in the vectorized baseline, not a claim of bitwise identity for all likelihood evaluations.

| Fixture | Exact evidence Z |
|---|---:|
| Narrow Gaussian | 2.939044218792335e-5 |
| Separated two-mode Gaussian mixture | 1.0023131875887373e-4 |
| Hard support x0<0.08, x1<0.5 | 1.2826671025480447e-4 |

Static nested sampler, 128 live points, multiple ellipsoid bounds, uniform constrained proposals, dlogz=0.01, remaining library defaults, one fixed configuration. New PCG64 seed tuples `[20261225,case_index,3,replicate_index]` with 3 cases × 12 distinct replicates; no tuning/evaluation leakage within this run. Independence is defined within these 36 distinct seed streams; cross-method comparisons remain descriptive, no paired statistical inference or claims of independent cross-method errors.

Actual evaluation cap is 32,768 log-likelihood invocations **per run**, including initialization, zero support and rejected proposals. Native library accounting can omit in-flight proposals, so the wrapper raises a dedicated exception before invocation 32,769. This is not a fabricated -infinity likelihood. No estimates are reported for hard-capped partial states; no additional calls or restarting them. Successful early stopping is not padded. Thus all methods receive the same maximum permissible evaluations, **not the same actual evaluation count**.

## Observed results

| Fixture | dlogz stops | Hard cap | Actual calls | RMSE Z/truth | Mean Z/truth | Replicate MCSE (mean Z/truth) | Median posterior quadrature ESS | CPU seconds |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Narrow | 12 | 0 | 105,550 | 0.18394 | 1.06552 | 0.05182 | 752.75 | 17.94 |
| Multimodal | 4 | 8 | 332,996 | 0.20264* | 1.02227* | 0.11628* | 844.31* | 56.16 |
| Hard support | 12 | 0 | 78,470 | 0.21435 | 1.04411 | 0.06325 | 677.09 | 16.86 |

*Multimodal summary statistics other than counts, total calls and CPU describe the four completed runs only and are censored; they cannot rank all-run performance against methods that completed all runs.*

Total 36 runs, 28 native estimated remaining-evidence criterion stops, eight hard budget caps, **517,016 actual log-likelihood calls** of 1,179,648 permitted; sum CPU 90.96 s and largest isolated worker peak RSS 61,584 KiB. No plateau terminal stops or other errors. Complete run native/wrapper counts agree exactly; the largest absolute discrepancy between log evidence and logsumexp(posterior quadrature weights) was 3.74e-14.

Hard support true prior mass is 0.04; the initial finite fraction across 12 runs was 0.03465–0.04825 (100–106 finite points, 2,176–2,944 initialization calls). The estimator uses the 3.2.0 prior-volume accounting and zero-likelihood plateau handling, not the conditional positive-support integral. Empirical evidence estimates are centered near the unconditioned known truth on this fixture, but do not prove general finite-support correctness.

Posterior quadrature weight ESS measures concentration of posterior quadrature weights, **not** independent sample size for marginal evidence. Replicate MCSE is the sample standard deviation of Z/truth across complete replicates divided by sqrt(number of complete replicates), and differs from the native model-based logZerr. Neither dlogz stopping nor ESS nor native logZerr constitutes physical DEB convergence or statistical calibration. Multimodal bounds generated large bootstrap enlargement warnings and 8/12 budget failures. This establishes a limitation of this fixed sampler configuration, not of all modern nested sampling. No further tuning/replication was performed.

## Decision boundary

These synthetic results alone select **no physical DEB estimator**. A physically exact DEB prior/likelihood, original model parity, independent adaptation/evaluation separation, full cost accounting, and pre-existing physical convergence/evidence-dominance criteria must be satisfied separately. No FPP/NFPP or FAP activation, no results from protected populations, and no integration into production.
