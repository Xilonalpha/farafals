# Upstream celerite2: scientific replay and native feasibility

**Research only.** No Android/JNI integration, alert/FAP promotion or production gates were changed.

## Provenance and dependencies

- Official [celerite2 v0.3.2](https://github.com/exoplanet-dev/celerite2/tree/657d0d7f63b2a2ccde82410b9746333f1aa26ca0), git commit `657d0d7f63b2a2ccde82410b9746333f1aa26ca0`, upstream MIT; official [PyPI release](https://pypi.org/project/celerite2/0.3.2/), sdist SHA-256 `91a90900037ab6e179f653a12d8d0c49fef1d0e9292b0dd5d0aa40ba00018415`. MIT notice must be retained for redistribution.
- Official C++ headers use Eigen submodule `d791d48859c6fc7850c9fd5270d2b236c818068d`. Eigen’s upstream COPYING.README identifies primarily MPL-2.0 plus file-specific included notices. Tested with `EIGEN_MPL2_ONLY`; before packaging preserve relevant MIT and Eigen notices and covered-source access as required by the actual files and distribution. The Python build uses pybind11 and scikit-build-core/CMake; standalone host core needs neither CPython, NumPy, JAX, nor pybind11.
- [Foreman-Mackey et al.](https://doi.org/10.3847/1538-3881/aa9332) describe semiseparable covariance and [the upstream API](https://celerite2.readthedocs.io/en/latest/api/python/) defines SHO parameters. The direct driver whitening touches version-pinned private Python state and is not an Android API.

The C++ fixture compiles against the exact upstream headers and checks two independent Eigen dense Cholesky results: max whitening error 2.22e-15, inverse error 1.56e-17 (g++ 14.2 host). An Android winner would require an explicit CMake target with pinned Android NDK and ABI, a thin tested bounded-memory JNI wrapper (sorted finite arrays and positive variances, no exceptions across JNI, cancellation/foreground resource control), and deterministic parity, latency/RAM, integration and APK package checks on devices. The app has no native target for this solver and no matching NDK toolchain was available in this test. Host results neither prove NDK compatibility nor indicate scientific benefit.

## Frozen-design observational comparison

This independent Python loop reads the original and shadow ephemerides/durations from the Kotlin control report’s **RAW_PDCSAP** arm and exactly the same 12 pinned native-120 MAST FITS (two discovery sectors and one distinct holdout per TIC). It verifies SHA-256, native cadence/BTJD, TIC/sector and raw FITS HDU sums. The same ephemerides are supplied to white and SHO arms; no extra period/epoch search and no retrospective recentering. The two discovery sectors train shared GP hyperparameters using only off-template cadences (independent GP realizations, per-sector normalization and profiled level/slope). Both arms select jitter from the same declared four-value grid. The SHO has fixed Q=1/sqrt(2), a 4×4 grid of amplitude and period-scale, and no fit to holdout flux. Conditional on the fixed kernel the response and each template are projected against the same generalized least-squares intercept/slope; all fit variances are conditional, not detection statistics. Holdout out-of-template comparison omits all frozen phase windows for both ephemerides and only profiles nuisance intercept/slope. Adjacent ACF uses cadence pairs genuinely ~120 s apart, not pairs across gaps. The trapezoid matched filter is not the Kotlin predictive event-count gate, and it is not SPOC TPS or SPOC bootstrap.

| TIC | Holdout off-template / accepted | SHO − white holdout log-likelihood | Adjacent whitened ACF white → SHO | Revised original-phase depth white → SHO (ppm) | Revised strongest positive shifted SHO (ppm) |
|---|---:|---:|---:|---:|---:|
| 100100827, WASP-18 | 4960 / 14358 | +14099.96 | .894 → .793 | 6537.97 → 85.49 | 270.43 |
| 377064495, negative comparison | 2336 / 16361 | +9.43 | .017 → −.004 | −87.32 → −64.67 | 27.85 |
| 309658221, eclipsing binary control | 10869 / 12938 | +11226.08 | .829 → −.129 | 27107.20 → 22328.72 | 15013.69 |
| 53847727, eclipsing binary control | 1974 / 14813 | +2506.28 | .943 → .036 | 3460.65 → 790.83 | 127.37 |

The SHO models improve held-out out-of-template likelihood in these chosen cases, but for the known WASP-18 positive the fitted transit collapses and a shifted phase exceeds it. Residual RMS 2.47 and lag-1 correlation .793 are unambiguous warnings of model misfit there. The maximum tested timescale wins in three cases and is not a measured physical limit. A correlated fit also cannot erase genuine secondary eclipses. Exact recovery of 75 ppm in eight paired synthetic known-template linearity checks only verifies the frozen linear estimator on shared noise, not sensitivity. No calibrated FAP, population false-alarm rate, occurrence claim, or robust detection below 100 ppm. These outcomes argue against deployment on current evidence.

```sh
python3 -m pip install celerite2==0.3.2 numpy==2.5.5 astropy==8.0.3
OPENBLAS_NUM_THREADS=1 python3 repair_audit/planet_hunter/replay-celerite2-shadow.py /tmp/celfits
git clone --branch v0.3.2 --recurse-submodules https://github.com/exoplanet-dev/celerite2.git celerite2-src
git -C celerite2-src rev-parse HEAD
git -C celerite2-src/c++/vendor/eigen rev-parse HEAD
g++ -std=c++17 -O2 -DEIGEN_MPL2_ONLY -Icelerite2-src/c++/include -Icelerite2-src/c++/vendor/eigen repair_audit/planet_hunter/celerite2-native-smoke.cpp -o /tmp/cel-native
/tmp/cel-native
```

The Python and host entry points were run; full observational output is stored alongside this document. No Android emulator or device check was attempted for this research-only path.
