# Flux inversion: two necessary checks before conditional Hunter calibration

**Research only; no FAP, FPP, NFPP, new planet or null certification.** This is a fixed, bounded follow-up to the already approved prospective synchronized-rank method. Motivated by the actual TESS inversion diagnostics of [Kunimoto et al. (2023)](https://doi.org/10.3847/2515-5172/acb149) and the [Tschudi preprint, v4](https://arxiv.org/abs/2607.23781). Both use inversion to investigate false alarms, not an assurance of a Hunter-specific invariant null. In particular, Kunimoto et al. describe gap-edge scattered-light artifacts; Tschudi uses symmetric masking before detrending. Their selection, photometry, detrending and searched statistics differ from Hunter's. Neither published result supplies Hunter's missing independent terminal-null units.

The exact development plan was written before computing this diagnostic, SHA-256 `e29a3c827ffb9c186054b6c08a31385abb2163b0b6327621833067b1694592f2`. Only six already conserved public regression FITS were used, 140,983 original accepted native rows and 92,254 original prepared rows. No new photometry downloads, protected data, algorithm search, B optimisation or controls were created. The previously independent numerical replay routines (exact GitHub bytes at 75efdaf) reproduce each original discovery A digest from the actual Kotlin/JNI receipt; only the sign-transformed diagnostic is new. Transformed values are artificial, not observations.

## 1. Invert observations before detrending, or invert the detrended data?

Let the original flux be f, the median of the accepted sector flux be m, its median trend be b, and the relative error be s=error/b. The transform f'=2m−f is an involution in exact arithmetic. Mean grouping, median smoothing and linear interpolation are equivariant under this affine reflection for the retained rows, so b'=2m−b. Relative detrending divides by that trend, however:
`y' = f'/b'−1 = −y b/(2m−b)`, and `s'/s=b/(2m−b)`. Thus y' and −y are generally not the same search input. Inverse-variance weights also change, even though the individual ratios y/s and −y'/s' coincide. The algebra was verified to maximum absolute residual below 6e−16 on all six original 120-second products, including the original grouped legacy branch. None changed its retained timestamps under the diagnostic.

| Existing public TIC | Sector | Max abs discrepancy (ppm) | RMS (ppm) | Max relative inverse-variance weight change |
|---|---:|---:|---:|---:|
|15363900|10|8.2961|1.0837|0.327%|
|15363900|11|7.0231|0.8621|0.305%|
|231717326|97|95.6296|8.4911|1.840%|
|231717326|98|184.3545|13.6956|3.182%|
|259377017|97|17.6859|1.5102|0.604%|
|259377017|98|13.5242|1.7953|0.633%|

The 184 ppm discrepancy is at the level of the weak-transit problem. It is an input-level numerical effect, **not** a measured change in detection efficiency, nor a statistical rejection of sign symmetry of a noise law. These targets are development-selected and two have known signals. A purported generator that inverts the prepared flux and calls it exactly equivalent to original-flux inversion is therefore incorrect. Any future raw-inversion experiment must rerun the actual preprocessing, not reuse its old weights or skip adaptive decisions.

## 2. Finite-group resolution versus independent invariance

For a uniform exact finite transformation orbit of size M and an inclusive rank, the observed orbit element itself is counted. Consequently the smallest possible nonrandomized exact rank fraction is at least 1/M (ties or stabilizers only increase it). To resolve 1% at all requires M≥100; sign flips require at least seven independently invariant blocks (2^7=128). A whole-observation sign flip has M≤2, and two independent sector flips have M≤4, regardless of available computation. Monte Carlo repetition with replacement does not improve the resolution of the exhaustive conditional rank; any extra randomized rejection would be a different decision rule, not approved by the frozen original protocol. This follows the exact finite-group logic in [Hemerik & Goeman](https://doi.org/10.1007/s11749-017-0571-1). It does not assert that any astronomical group is invariant.

Counted the actual contiguous sequence of accepted prepared timestamps at the existing Hunter 0.25 d gap boundary and, separately, 0.5 d (literature contrast). Both definitions gave identical counts here.

| TIC | A blocks | B blocks | Optimistic sign-group order | Best possible inclusive exact resolution |
|---|---:|---:|---:|---:|
|15363900|2|2|16|6.25%|
|231717326|4|5|512|0.1953125%|
|259377017|4|5|512|0.1953125%|

Even the optimistic block-sign construction cannot reach 1% for the first real fixture. The other two have enough hypothetical group elements, not evidence that the transformations are valid. A break in data is not proof of joint sign invariance, and shared detector/systematic noise can couple blocks. Splitting them further merely to increase the orbit would change the null model without justification. Nor does an orbit rank on these fixtures establish the original protocol's population-level 97.5% rate bound.

## Consequence

Do not replace the required calibrated terminal statistic by inversion, independent sector sign flips, post-detrend sign changes, or a gap-defined sign group. Exact conditional null legality and external null data remain gates; more repeated draws cannot rescue the two-sector or four-block exact rank. No thresholds, production or original protocol changed; 0 certified independent terminal-null units remains the status. The result is a concrete restriction on one candidate null mechanism and a reproducible preprocessing diagnostic, not validation of the motor.

## Reproduction

Run `audit_inversion_feasibility.py <custody 15363900> <custody 231717326> <custody 259377017> research/hunter-completion-8d86 research/hunter-completion-8d86/audit_residual_raw.py` from the exact research checkout, using the three existing public custody packages and the original source-file hashes recorded in the result. See the preceding public terminal reports for exact artifact SHA and run IDs. No full BLS grid is recomputed. Result SHA-256: `69ea712ee19ef3f2c79d4b7ab047b5561b9b6baedfe75758f2eb73d0b0b5fe10`.
