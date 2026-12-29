# A-only template comparison for all existing same-period standard/native pairs

This follows the exact same-period B membership contrast (11cd10e)
without choosing a geometry from its B result. The fixed plan hash
c21c79bbc8dbadab71dc1fe74f3d08f5936146a14b6073c771b1283fbae3bbff
covers all four original pairs (three public regression targets, one
residual pass). Seven unique geometries; the identical residual pair
is an alias, not a separate fit. Only original A FITS, original A-derived
residual mask, and pre-existing original model settings are used.

Both sealed clocks are evaluated with the SAME exposure-integrated
trapezoid, native or exact grouped observation operator, intercept,
linear trend and signed primary depth. No clock or covariance is fit
from B. The three already used fixed covariance references are
reported white errors, OU 400 ppm/0.02 d and OU 1000 ppm/0.08 d.
The conditional depth/error squared equals the nested baseline versus
fixed-template GLS delta chi-square. This identity was independently
checked with whitened QR and nested residual differences for every
fit, not interpreted as calibrated significance. The conditional
covariance does not include fitted hyperparameters or search selection.

The input includes 14,833 + 3,272 + 3,084 + 30,304 actual prepared A
cadence/group instances, with actual FITS hashes and prior exact
prepared identities verified. The exact A input SHA is
3478abed4959c8bf228fe6a8047565f50e77c89f6d0e230e6484400279b891c9.
Original Kotlin trapezoid and normal solver are reused, independently
compared with analytic exposure profile, semiseparable OU covariance
whitening and QR. All 21 fixed fits agree: maximum absolute differences
depth 1.1623e-16, conditional error 5.8547e-18, signed z 6.2528e-13,
conditional gain 2.2556e-10. Two Kotlin and two Python executions
are byte-identical.

## Actual changes in A-only conditional delta chi-square (native minus standard)

| Public case | White | OU 400 ppm | OU 1000 ppm | Prior B standard -> native (supported/covered; controls) |
|---|---:|---:|---:|---|
| TIC15363900 | +0.02209 | +0.07902 | +0.10536 | 0/6;0 -> 0/6;0 |
| TIC231717326 pass 1 | +545.43322 | +295.28173 | +134.89316 | 17/17;0 -> 17/17;0 |
| TIC231717326 pass 2 | 0 (alias) | 0 | 0 | 1/4;0 -> 1/4;0 |
| TOI-270 (TIC259377017) | +76.76654 | +32.42083 | +14.28852 | 7/7;1 -> 7/7;0 |

All nine nonidentical fixed comparisons favor the native geometry in
A under these particular reference models, with positive signed depth.
For TOI-270 the relative gains are 3.9833%, 4.9389%, 7.9191%; the
past observed B control difference was explained by the A-only epoch
shift in 11cd10e. The gain is not a switch based on B, nor a proof the
native objective is globally superior. It is concrete developmental
support for comparing these pre-existing A-only refinements prospectively
under an independently qualified common false-alarm protocol.
This sample is neither independent validation nor matched-FAR, and
two routes with improved conditional A fits have no improvement in
B repetition. No novel planet is asserted, no selection rule is
activated in production, and no filters are relaxed.

Reproduce with the pinned originals and previous evidence folder:
python prepare.py <base> (generates the content-addressed A_INPUT.bin),
compile RunAOnlyPairedGeometry.kt with the exact existing
ExactRawFitsCadence.kt, HunterJointTransitDiagnostic.kt and
HunterCorrelatedTransitDiagnostic.kt using Kotlin 2.0.21 target JVM17;
run jar A_INPUT.bin to create KOTLIN.tsv; then verify.py <base>.
No raw observations duplicated, no new data requests, no protected
populations, no FAP/FPP/NFPP or APK.
