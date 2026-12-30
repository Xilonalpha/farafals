# Block-shuffle generator: measured preservation and failures on actual TESS photometry

Contemporary motivation: the 2026 [Exoplanets Campaign dataset](https://doi.org/10.5281/zenodo.23129155), DOI registry authenticated through DataCite (HTTP 200), describes a negative-control run of 45,000 block-shuffled targets. The author's [project page](https://vivianweidai.com/projects/20261004%20Exoplanets/) reports zero candidate promotions among those controls, drawn from 103,215 target-sector series. This is external, algorithm-specific and block-shuffle dependent, not a null certificate for Hunter. No individual row from the dataset was obtained, and we do not claim independent reproduction of its algorithm. DataCite metadata alone are not the underlying experiment. The 2026 Ariel candidate FPP dataset DOI 10.5281/zenodo.24478394 also has authenticated metadata but Zenodo returned HTTP 403, so no individual FPP/NFPP were imported; no retry or protected data.

## Controlled perturbation of conserved public observations

Use the existing independently verified four FITS LC products on two already-public regression stars, strict common spacecraft CADENCENO and quality/known-event mask, eight physical orbit-pairs, both SAP/PDCSAP and two fixed scales 30 and 90 cadences (1h/3h), all fully observed blocks. No new star selection, downloads, synthetic observations presented as real, or search rerun. Shuffling reorders observed block means as an explicitly labelled null-generator diagnostic; it is not the Dai implementation or a complete Hunter null simulation. For each of 32 groups, apply the 32 fixed seeds specified in PLAN.json and compare independent order permutations with a shared order permutation. No observational independence or p-value inferred.

A common permutation preserves every contemporaneous sum, cross-product, variance, and Pearson correlation exactly (up to rounding); independent permutations generally do not. For mean-centered a,b, independent uniform permutations give E[sum_i a_i b_perm(i)]=0 by the zero sums. But adjacency is not invariant under a common permutation, so preservation of zero-lag cross-target dependence is insufficient for preserving time correlations or absolute spacecraft-time dependence.

| Flux / block | Observed mean absolute pair correlation (8 orbit groups) | Mean absolute value of each group's 32-permutation mean (independent orders) | Observed mean absolute adjacent-block serial correlation (16 star-orbit groups) | Mean absolute value of each group's 32-permutation mean (synchronized orders) |
|---|---:|---:|---:|---:|
| SAP, 1h | 0.56614 | 0.01036 | 0.95444 | 0.00980 |
| SAP, 3h | 0.57594 | 0.02685 | 0.97430 | 0.03366 |
| PDCSAP, 1h | 0.15714 | 0.00841 | 0.81279 | 0.01082 |
| PDCSAP, 3h | 0.19964 | 0.02168 | 0.85393 | 0.02722 |

1,429 complete 1h blocks and 415 complete 3h blocks (reused in both flux variants). All 1,024 synchronized pair-correlation invariance checks hold within 1e-11, and independent explicit centered arithmetic and NumPy Pearson agree within 1e-12. Two complete runs byte-identical. These are unrelated to the 97.5% acceptance threshold: descriptive dependence coefficients, not calibrated rates or statistically independent samples. Slow stellar variability can contribute to the high original serial coefficients. No causal attribution is attempted.

This rules out assuming arbitrary independent block shuffles preserve the observed cross-target dependence or assuming a synchronized shuffle preserves the observed time dependence. It does not show that no conditional block scheme can be validated. A Hunter generator has to separately preserve or explicitly model both types of dependence and the exact fixed observational mask, and be validated on independent controls before using it. FAP/FPP/NFPP remain unavailable. No thresholds, production or protected populations altered.
