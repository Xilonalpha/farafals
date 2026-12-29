# Upstream TLS, Wōtan and Astropy BLS on the Kotlin control cohort

The same 18 digest-pinned official SPOC 120-s TESS FITS products, the same six TICs, and identical discovery/discovery/holdout sector roles from `kotlin-coherent-control-products.tsv` are used here. Both prior metadata exclusions remain excluded. All FITS checksums, TIME/duration units and chronology are enforced by the existing independent reader. This is a fixed, retrospective known-target science comparison, **not** an unbiased null or a production decision. There are no new production callable code, alerts, FAP numbers, release dependencies or threshold changes.

## Reference engines and version boundary

- [TLS 2.0](https://pypi.org/project/transitleastsquares/2.0/) (MIT), [Hippke & Heller](https://doi.org/10.1051/0004-6361/201834672). The published wheel was executed unchanged. TLS 2.0 requires NumPy, numba and tqdm at runtime; batman is a test extra in this version, not its runtime model.
- [Wōtan 2.0](https://pypi.org/project/wotan/2.0/) (MIT), [Hippke et al.](https://doi.org/10.3847/1538-3881/ab3984). Fixed iterative Tukey biweight arm using NumPy, numba and SciPy, without ancillary spline, GP or catalog optional packages.
- [Astropy 7.1.1 BLS](https://docs.astropy.org/en/v7.1.1/timeseries/bls.html) (BSD-3-Clause). The library's likelihood scorer is executed with a project-selected frequency grid and explicit duration grid, not `autopower` defaults and not TLS's grid. The underlying [Kovács et al. BLS](https://arxiv.org/abs/astro-ph/0206099) is a box-profile search; TLS uses limb-darkened transit profiles and its own duration/grid rules.

The three official wheel bytes were independently downloaded and matched to PyPI SHA-256; license identifiers were checked in wheel metadata and installed license files. See `reference-upstream-wheels.json`. NumPy/SciPy/Numba/tqdm and supporting versions are pinned with the Python 3.12 requirements. Runnable reference scripts are not vendored upstream software or Android integration.

## Fixed protocol

1. Build an independent, broad Astropy BLS seed from **raw PDCSAP discovery sector A only**, within the existing manifest's search band. Use no catalog timing priors. Refine both upstream methods inside an identical ±0.3% neighborhood of this seed, clipped to that band, on the concatenated **A+B** discoveries. The previous Kotlin results come from their own frozen Kotlin seed, so cross-method ranking is conditional on both pipeline choices; it is not a template-only comparison. BLS uses the three predetermined manifest durations, 8-fold phase oversampling and a span/duration frequency-drift constraint. TLS uses its native grid (oversampling 3; minimum 3 transits; duration grid step 1.1; default transit template) and **one generic solar mass/radius prescription for all targets**, not stellar estimates fitted to these examples. An empty upstream TLS grid is recorded as such; it is not evidence against a transit.
2. Run each upstream method both on raw normalized PDCSAP and independently Wōtan-flattened A/B, resetting the trend for each sector. Wōtan window = max(0.5 d, five times largest manifest duration), gap tolerance 0.25 d, no known-transit mask or output-based tuning. Use the same raw BLS seed for both arms. Unusable trend values are filtered rather than imputed, and flux uncertainties scale with the trend. All upstream and BLAS/Numba threads limited to one. The 500M row-visit envelope is a research resource guard, unrelated to app coverage.
3. Before opening the third FITS's flux, freeze each period, epoch and duration. Evaluate **all** predictions (including the saved Kotlin coordinates) on raw, identical held-out values with a shared signed, finite-exposure trapezoid/local-slope matched statistic. Require a minimum of three in-transit cadences and three points on both outside wings; report number bracketed, nominal signed depth/score in both temporal halves, and 1/8, 1/4, 1/2, 3/4 phase controls. Do not select a winning arm by the holdout. The test width is each method's proposed duration, so coverage and score magnitudes can change with template duration. Same photometry and evaluator do not imply identical hypotheses. The checks are not independent null draws; the “formal score” is not a calibrated sigma or probability. Native BLS likelihood, TLS SDE and Kotlin internal improvement are in unlike units and **not compared numerically**.
4. This reference comparison does not call the Android acceptance validator on Python candidates. The original Kotlin validator logs remain in the previous control report; the table below recomputes all candidates uniformly in the signed independent verifier. No app gate is weakened.

## Results: 18 FITS, 174 frozen-or-shifted rows

Nominal formal score (bracketed transits), held-out. Raw upstream arms shown; Wōtan no numeric change on the first four observed rows where the fitting arms were valid, and its remaining cases are reported separately. A short-duration TLS box without 3 sampled rows has no measured score, not a null result.

| Held-out product | Astropy BLS raw | TLS raw | saved Kotlin raw | Observation |
|---|---:|---:|---:|---|
| WASP-18 S29 | +127.49 (21) | +156.83 (21) | +42.52 (21) | Bright known positive aligns in all; strongest positive shifted scores +20.22/+20.11/+13.74. |
| TOI-561 S45 | −2.13 (50) | empty grid | −2.16 (50) | Neither BLS nor Kotlin recovers a dip at frozen phase. TLS solar model domain excludes this short-period envelope; this does not evaluate TLS with appropriate stellar parameters. |
| Pulsating EB 309658221 S3 | +72.42 (2) | +88.52 (2) | +69.17 (2) | Strongest positive phase-controls +73.25/+87.10/+68.66, respectively. All can strongly fit a known stellar binary. |
| Grazing EB 53847727 S84 | +22.06 (26) | no covered windows | +20.06 (26) | Both BLS and Kotlin match the quarter-orbit alias with no positive phase controls; TLS likewise selects ~0.75277 d, but proposes ~4 min duration (zero covered windows under this protocol). Sparse coverage is not successful physical rejection. |
| AU Mic S95 | +0.17 (28) | no finite period | no Kotlin seed | Wōtan BLS +4.92 (28, +106 ppm) versus strongest shifted +2.20; Wōtan TLS +2.16 (29) versus shifted +2.61. Detrending can strengthen an ambiguous subday feature; not a detection. |
| Proxima Cen S38 | +0.75 (49) | empty grid | no Kotlin seed | Wōtan BLS −1.79 (49), strongest shifted +3.12; same TLS empty-grid blocker. Not an observationally adjudicated null. |

Both preprocessing arms identically encountered the upstream empty-grid guard for TOI-561 and Proxima. The generic solar prescription uses a minimum orbit distance of three stellar radii in the upstream grid, excluding the TOI-561 and Proxima ~0.45–0.52 d windows. The run did **not** retune the stellar prior after seeing those outcomes; a realistic TIC-prior follow-up is a separate experiment. Raw AU Mic TLS returned no finite period; Wōtan result exists but is weaker than a phase control. Numerical files preserve all arms, comparable coverage metrics, periods, epochs, per-arm row counts, grid sizes and documented abstentions.

The negative controls give the important result: the library's established shape does not remove all aliases, and a high quality pipeline statistic is not a classification of astrophysical origin. This selected suite does not establish that one library is generally superior or Android-ready.

## Reproduce

From repository root, Linux x86_64, CPython 3.12:

```sh
d=repair_audit/planet_hunter
python3 -m venv .venv-reference
.venv-reference/bin/pip install -r "$d/reference-tls-wotan-requirements.txt"
.venv-reference/bin/python "$d/replay-reference-tls-wotan.py" /tmp/reference-fits --self-test
.venv-reference/bin/python "$d/replay-reference-tls-wotan.py" /tmp/reference-fits > rerun.tsv
cmp rerun.tsv "$d/reference-tls-wotan-results.tsv"
```

With a cold cache, the upstream Numba compilation can take a minute. End-to-end replay tested with the already-local SHA-identical FITS products, and the synthetic upstream algorithm self-test was executed separately. This audit does not exercise Android runtime, live scheduling, CI, or a release APK.
