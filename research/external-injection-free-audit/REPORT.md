# Injection-free controls are not automatically astronomical nulls

This evaluates the source of the public [Comparing Exoplanet Transit Detection Pipelines Under Realistic Noise and Data Gaps benchmark](https://github.com/branefungus/transit-recovery-benchmark-public/tree/40aa0b75bf23f14bed13b66c8f3fcba7be1b9ace) at exact commit 40aa0b75bf23f14bed13b66c8f3fcba7be1b9ace. The source selects 30 bright CP/KP hosts, collects a single light curve per host, and creates 80 injection-free trials per host using four noise/gap cells and 20 seeds. The null path copies the original flux, adds centered OU/white noise, and removes randomly located blocks. It does NOT remove existing astrophysical signals except any unintentionally affected by its generic 8-MAD clipping. The detection-score analysis separately drops nonfinite outcomes from both denominators. The pipeline runner supplies the true simulated duration and impact parameter to all methods. These are legitimate limitations of an injection-focused development benchmark; this is not an assertion that the authors claim astronomical null certification. The depth range is 800–3000 ppm, not the weak 50–120 ppm regime.

The original generator, config and supporting scripts were pinned via Git blob hashes and SHA-256. Before evaluating outcomes the PLAN fixed all four previously preserved public S97/S98 SPOC LC products of two already studied regression hosts, with all four independent A-sector catalogue clocks. The adapter uses strict QUALITY=0, finite flux/error/time and positive error; exact external CSV normalization and clipping then run the original null-generation functions with its unchanged 80 seeds per product. This is not a reproduction of their star sample, Lightkurve quality selection or five full search pipelines. No new observations. No clock fitting in B.

All 114,450 admitted rows across four products survive the external clipping. Evaluate the signed unweighted flux contrast between the observed samples in the known-clock central interval and immediately adjacent two flanks of equal total length, on precisely the same retained timestamps before and after the generated noise. All 320 transformations and 640 fixed-clock contrasts are computable; independently evaluated with NumPy means and scalar compensated sums. All 640 baseline contrasts and all 640 perturbed contrasts remain positive. No significance cutoff was applied.

| Public developmental clock | Sector | Original contrast (ppm) | Median after injection-free generator (ppm) | Positive contrasts |
|---|---:|---:|---:|---:|
| TIC 231717326, catalogue clock 1 | 97 | 7982.94 | 7990.95 | 80/80 |
| TIC 231717326, catalogue clock 1 | 98 | 8049.27 | 8033.75 | 80/80 |
| TOI-270, clock 1 | 97 | 3306.10 | 3312.34 | 80/80 |
| TOI-270, clock 2 | 97 | 2702.70 | 2689.99 | 80/80 |
| TOI-270, clock 3 | 97 | 969.46 | 970.36 | 80/80 |
| TOI-270, clock 1 | 98 | 3295.95 | 3318.56 | 80/80 |
| TOI-270, clock 2 | 98 | 2649.26 | 2650.01 | 80/80 |
| TOI-270, clock 3 | 98 | 928.17 | 925.29 | 80/80 |

This demonstrates preservation of known-clock downward contrasts, not blind recovery or detection significance. Independent seeds are conditional replicates of the same original realized stellar observations, not independent stars. Even in the *hypothetical* favorable iid zero-exceedance case, 30 independent units would imply a one-sided 97.5% exact binomial upper limit of 11.5703%, not the 1% frozen boundary. Neither the published 2400 trials nor these 320 transformations establish independent Hunter controls. Their observed SNR curve is not the whole adaptive Hunter terminal score. Do not use this dataset as a substitute for the independent null cohort. The separate positive-injection design may be informative as method development but does not support a weak-signal calibration claim or independent B validation.

Original source kept locally; reproduce by retrieving the exact source commit files, preserving pinned original public FITS archives and A clocks listed in audit.py, then executing audit.py. No external source redistributed, no population membership check, no protected data access, no gate or production change, FAP/FPP/NFPP null. RESULT SHA-256 2ae7e2750cdea314ba5c960a832b0c6c934b4ba266b6f5d2a6e206078d0677f2.
