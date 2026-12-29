# Held-out B check of the only two A-native objective changes

The immediately preceding all-window experiment found two changed
within-period phase/duration winners when the original native library's
existing SNR objective replaced its likelihood objective, without
changing the winning period within any of the four existing shortlists.

The exact A-only plan (SHA
2c5f10a082bfd5228bdf9028868c68fc11e14826fff380b97adb6d66f96d9360)
was fixed before B evaluation. It includes **all** changed geometries,
not a B-selected subset. Original A reference epoch is independently
reconstructed and the original archived epoch/width match exactly.
The new epochs and durations are derived exclusively from the
unchanged vendored native objective-0 return and A reference time.
The original periods, B products and conditional covariance reference
families are unchanged. No post-selection optimization on B.

Only the original already-held B LC FITS were read: 3,227 grouped
observations (25,802 native cadences) for TIC231717326 and 28,918
native observations for TOI-270 (TIC259377017). All original input
identities, bytes and admitted row counts verified. The two original
integer B-support/control checks exactly match their archived
prehistory/refit receipt; the original continuous B fits are reused
without rerunning those fits. New fixed alternate geometries are
evaluated under exactly the prior joint trapezoid and the three
predeclared white/OU covariance parameter sets. All 5 signed phase
fits and 4 primary-minus-control contrasts are retained; group
exposure averaging and OU covariance use the original validated
operator. For native cadences the same operator reduces to singleton
groups. These fixed model errors do not incorporate a fitted stellar
covariance or selection uncertainty.

| Public regression and A rank | P (days) | Epoch shift (min) | Duration old → new (h) | B supported / covered old → new |
|---|---:|---:|---:|---:|
| TIC231717326 rank9 | 2.3389554 | +1.3157 | 3.9470 → 3.2892 | 4/16 → 2/16 |
| TOI-270 rank7 | 5.6485475 | +6.3546 | 2.6478 → 2.1182 | 0/7 → 0/7 |

TOI-270 retains one phase-.5 control hit with either geometry.
TIC231717326 retained zero hits across the three original phase
controls in both cases; lack of support is not sufficient coverage
for a validated signal. Across the same three fixed noise models,
the signed primary conditional B z changes:

| Public regression | White | Fixed OU .0004/.02d | Fixed OU .001/.08d |
|---|---:|---:|---:|
| TIC231717326 | -0.014 → -1.922 | -1.347 → -2.459 | -5.512 → -5.068 |
| TOI-270 | -0.337 → +0.137 | -0.443 → -0.100 | -0.708 → -0.343 |

Thus the positive A gain does not yield repeat support in B. Neither
alternative meets the original repeat criteria; the small positive
white-only signed depth for TOI-270 is not evidence of a robust
validated transit. This is a negative bounded development comparison,
not an independent population assessment or proof of zero sensitivity
gain everywhere. Do not activate the alternate objective on this
evidence or weaken any gate.

The original Kotlin joint profile and original normal-equation solver
were invoked via the previously verified group observation adapter;
only input hash, dataset size bound and number of fixed clocks changed.
Actual Kotlin/JVM 2.0.21 target17 versus independent QR solution:
**6/6 fits, 108 numeric values and 30 template counts** agree.
Max absolute depth / error / contrast / contrast-error discrepancies:
7.92e-17 / 1.08e-18 / 1.32e-16 / 8.67e-19 respectively.
Both separate Python and Kotlin runs were byte-identical.
Full output SHA 4473979d33df1d8f337071069031ee6341cfddba2a66b120e1afb57f8e15e794,
Kotlin TSV SHA 3c11982e6e9a68189cc0ea71f1268c55f75a373551ec339096da477447aa6bb8.
The binary input is generated from the already retained original FITS
and is not duplicated. Source and exact input pins are in the scripts.

No production code, threshold, catalog classification or protected
population was altered; no new observation download. The FAP/FPP/NFPP
remain unavailable. This closes only the two actual new geometry
checks from the prior observed A-envelope experiment, not the
scientific calibration or complete adaptive family.
