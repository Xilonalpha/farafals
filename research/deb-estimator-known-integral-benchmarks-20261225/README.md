# Known-integral numerical evidence benchmarks (2026-12-25)

**Synthetic numerical tests only.** No observational light curves, real stellar parameters, catalog identifiers, physical DEB model changes, posterior candidate probabilities or production changes are present here. These are bounded research studies, not validated FPP/NFPP, not a DEB estimator selection, and not scientific acceptance of Hunter.

## Experimental design

Two separately frozen protocols were executed before inspecting their respective outputs. The first is an auxiliary comparison of Neal's **Annealed Importance Sampling** (not adaptive importance sampling), annealed resample-move Sequential Monte Carlo (SMC), and classical static nested sampling with exact constrained-prior uniform rejection (direct NS). The second is **Adaptive Importance Sampling** using a defensive mixture and independent pilot/evaluation streams. No modern nested package was available in this local environment; direct NS is not dynesty. No comparison to an unavailable model implementation is implied.

All four methods were tested on the same three fixed five-dimensional uniform-unit-cube likelihoods: narrow separable Gaussian, two separated Gaussian modes, and a hard-support Gaussian with 4% prior viability and true log likelihood `-inf` elsewhere. Exact evidences from the product of truncated Gaussian integrals, summed over modes when applicable:

| Synthetic fixture | Exact evidence Z |
|---|---:|
| Narrow | 2.939044218792335e-5 |
| Multimodal | 1.0023131875887373e-4 |
| Hard support | 1.2826671025480447e-4 |

Each case/method used 12 predetermined independent replicate seeds and exactly **32,768 total likelihood evaluations per replicate**, including pilot, initialization, adaptation, proposals, mutation, rejected or discarded draws. First protocol: 108 runs = 3,538,944 likelihood evaluations. Second: 36 runs = 1,179,648 evaluations (8,192 uniform pilot + 24,576 independent evaluations per run). Combined: 144 runs, 4,718,592 likelihood evaluations. For the adaptive method, the normalized proposal was 0.2 uniform + 0.8 fitted mixture of four independent-product truncated Gaussians; all pilot training draws were excluded from the reported evidence estimate. Hard-support impossible draws retained their zero likelihood. No conditioning-away of support mass.

## Actual independent-replicate results

Numbers are descriptive numerical errors on the three fixed synthetic fixtures. Relative RMSE is the root mean square of Zhat/Zexact−1, not a scientific classification threshold.

| Fixture | Method | Mean Zhat/Zexact | Replicate SD (ratio) | Relative RMSE | Relative MCSE of replicate mean |
|---|---|---:|---:|---:|---:|
| Narrow | Annealed IS | 0.583889 | 0.554566 | 0.674584 | 0.274178 |
| Narrow | SMC | 0.966961 | 0.228237 | 0.221004 | 0.068138 |
| Narrow | Direct NS (capped) | 1.342929 | 0.660153 | 0.719087 | 0.141906 |
| Narrow | Adaptive defensive IS | 0.823107 | 0.266303 | 0.310320 | 0.093396 |
| Multimodal | Annealed IS | 1.062528 | 0.447262 | 0.432762 | 0.121515 |
| Multimodal | SMC | 1.034753 | 0.172178 | 0.168471 | 0.048034 |
| Multimodal | Direct NS (capped) | 1.106494 | 0.349496 | 0.351154 | 0.091181 |
| Multimodal | Adaptive defensive IS | 0.999117 | 0.028243 | 0.027055 | 0.008160 |
| Hard support | Annealed IS | 1.626495 | 1.085036 | 1.213132 | 0.192575 |
| Hard support | SMC | 0.953417 | 0.293951 | 0.285266 | 0.089002 |
| Hard support | Direct NS (capped) | 1.093899 | 0.442779 | 0.434203 | 0.116847 |
| Hard support | Adaptive defensive IS | 0.957900 | 0.088615 | 0.094713 | 0.026705 |

The three annealed IS median raw trajectory ESS values were 5.73, 15.12 and 1.90. Zero of 36 passed the previously used comparable raw-importance-weight engineering checks (ESS ≥100, relative MCSE ≤0.10, max normalized weight ≤0.05, top-ten normalized weight sum ≤0.25). Adaptive defensive IS median evaluation ESS was 32.70, 1966.50 and 263.37; 1/12, 11/12 and 8/12 (20/36 total) passed those checks. These are numerical weight diagnostics, not physically calibrated thresholds. Adaptive IS was most accurate on these fixed multimodal/hard cases, but narrow-fixture pilot median ESS 3.51 led to poor fit and high independent evaluation variance. The same-call SMC had lowest measured relative RMSE on the narrow fixture.

SMC median final particle-weight ESS was 509, 330, 373, but median ancestry-weight ESS only 8.79, 34.78, 13.12; terminal normalized particle weights after resampling emphatically do not establish independently informative paths. Its median minimum pre-resample ESS was 233.5, 239.5, 23. The direct-NS estimates all reached the fixed budget cap, with median estimated live contributions 99.81%, 76.49%, 80.58% respectively, so **none is a completed/converged nested-evidence estimate**. Their posterior quadrature ESS (6.82, 56.37, 19.60) and model-based approximate evidence errors are not raw importance-path ESS or independent-replicate MCSE. Wide spread and unresolved evidence tails are reported rather than hidden. This exact uniform rejection benchmark is not an assessment of efficient modern constrained-prior nested algorithms.

For hard support, prior pilot viability median was 0.04016 in adaptive IS (known 0.04); evaluation viability median rose to 0.76239 under the learned proposal. That higher fraction is not prior mass. Correct L/q accounts for support through the likelihood and normalized proposal, including zero likelihood outside the support; multiplying by the evaluation viability fraction again would be wrong.

No method has been selected for the physical DEB integrand. Exact original physical transform parity (including discrete draws, hidden random variates, priors and impossible observations) and a justified independent convergence experiment on the actual model must pass before any DEB evidence/FPP/NFPP claim. A same-call synthetic benchmark does not establish real astrophysical performance, and previous paired-budget/four-seed tests are not silently replaced by the 12-replicate summaries.

## Reproduction and integrity

Actual environment: Python 3.12.16; NumPy 2.3.5; SciPy 1.17.0; Linux; one BLAS/OMP thread, two fork workers, fresh subprocess per replicate. No additional libraries were installed. Actual elapsed child CPU and peak RSS are retained in raw results. Process RSS includes the interpreter/import baseline, and CPU sums are not wall-clock elapsed time or Android performance. Approximate aggregate child CPU: 5.04 s for the first benchmark and 1.69 s for the second. Peak process RSS ~38–39 MiB and ~53 MiB respectively. Runtime fields will vary on other computers.

Run from this directory using the exact frozen source and seed schedules:

```sh
sha256sum -c SHA256SUMS.txt
OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1 python -B annealed-smc-direct-ns.py
OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1 python -B adaptive-defensive-is.py
```

The original stdout from the first execution is stored in two files split only at a line boundary. Concatenation SHA-256: `e2d53659bdd9cfae17a22cb25c2669e6172d4dd048f6c0bb5814c99bfb8b47aa`. The second stdout SHA-256 is `f0eaec71f7c6e73fafaca9d987c7a116f46be3d2a6154f13be44026df468bed1`. Every raw replicate row is retained, including all cap-reached results. No rerun was used to generate these archived logs. The first script's raw summary field `relative_mcse_mean` is SD(Zhat/Zexact)/sqrt(12), in truth-normalized units; for the displayed relative MCSE table it is divided by mean Zhat/Zexact. The adaptive script's same-named field already divides by the estimated mean. Neither should be confused with within-trajectory, within-particle or model-based nested error estimates.

## Primary method references

- Neal, R. M. (2001). Annealed importance sampling. *Statistics and Computing* 11, 125–139. [Original author's preprint](https://glizen.com/radfordneal/ftp/ais-rev.pdf).
- Hesterberg, T. (1995). Weighted average importance sampling and defensive mixture distributions. *Technometrics* 37, 185–194. [DOI](https://doi.org/10.1080/00401706.1995.10484303).
- Del Moral, P., Doucet, A., & Jasra, A. (2006). Sequential Monte Carlo samplers. *JRSS B* 68, 411–436. [DOI](https://doi.org/10.1111/j.1467-9868.2006.00553.x).
- Skilling, J. (2006). Nested sampling for general Bayesian computation. *Bayesian Analysis* 1, 833–859. [DOI](https://doi.org/10.1214/06-BA127).
- Schittenhelm, D., & Wacker, P. (2020; revised 2021). Nested sampling and likelihood plateaus. [arXiv:2005.08602](https://arxiv.org/abs/2005.08602). The hard zero-likelihood plateau was handled by the explicit initial prior-support estimate, not conditioned away.
- Speagle, J. S. (2020). dynesty: a dynamic nested sampling package for estimating Bayesian posteriors and evidences. *MNRAS* 493, 3132–3158. [DOI](https://doi.org/10.1093/mnras/staa278). Cited as an external methodological reference only; **dynesty was not executed in these archived runs.**
