# Celerite2 direct numerical cross-check of Kotlin OU fits

Observations: 14 original SHA-pinned MAST TESS SPOC PDCSAP native-120 s FITS
for seven selected TICs (three planets, four eclipsing binaries), 224,028
accepted cadences total. All 168 deterministic fit cases are reported (7 TIC
× 2 distinct sectors A/B × 4 fixed phases × 3 covariance models). FITS SHA,
target, sector, cadence, flux column, quality mask and complete errors are
checked by the replay; parser/detrender/fit are the production Gradle JVM
classes, not a surrogate. Git checkpoint bee2ae07175a7c5ee82c943d0eddd9e34cf070f2
and no changes relative to that commit in the Kotlin numerical input files.

Each template holds the original A-derived period, BTJD epoch and duration
fixed on both sides. Fixed phases 0, 1/4, 1/2, 3/4; no offset search in B.
Nuisance baseline level/slope and second template as in Kotlin. The reference
uses an independent piecewise trapezoid antiderivative integrated over 120 s.
Noise models: reported white errors alone; or add exact exponential
a^2 exp(-|lag|/tau), (400 ppm, .02 d) or (1,000 ppm, .08 d).
Use upstream celerite2 0.3.2 RealTerm and GaussianProcess.apply_inverse for
correlated models, NumPy 2.3.5 for generalized normal equations; no
retuning or synthetic measurement. Solve for coefficients and covariance of
the fixed design from X^T C^-1 X, keeping data/component weighting identical.

Worst absolute Kotlin-reference difference: depth 1.28111424e-8 ppm and
conditional error 1.36424e-11 ppm; all 168 compare successfully. Replaying all
14 original FITS and running the independent comparison twice produced
byte-identical reference TSV. No shared repository source changed.

This shows solver parity only: the Gaussian model assumes stationary
exponential covariance evaluated at exposure midpoints, not box-integrated
noise covariance, and hyperparameters and ephemerides are fixed. Error
excludes uncertainty in the noise/time models and multiple hypothesis
selection. Fixed phase offsets of the same B light curve are not independent
controls, and a pooled depth can hide empty alternates; several known binaries
still produce strong fits. Preserve morphology, independent repeated event
and binary controls. Do not promote this arm, add to Android, or infer FAP.

References: [Foreman-Mackey et al.](https://doi.org/10.3847/1538-3881/aa9332),
[official API](https://celerite2.readthedocs.io/en/latest/api/python/),
[upstream MIT license at v0.3.2](https://github.com/exoplanet-dev/celerite2/blob/v0.3.2/LICENSE).
The installed Python package is used as external reference only.

Reproduction from the parent working directory:
1. Build normal debug Gradle Kotlin classes into the directory referenced in
   `run-kotlin.sh`; point toolchain variables/paths in the script to the
   local JDK 21, Kotlin and jars as needed.
2. Place the original inputs at the paths in `frozen.tsv` (it pins exact bytes
   by SHA-256); run `bash hunter-ou-reference/run-kotlin.sh`.
3. Install celerite2==0.3.2 and numpy==2.3.5 into an isolated environment;
   run `OPENBLAS_NUM_THREADS=1 python hunter-ou-reference/compare.py`.
