# TOI-6255 b: blind short-period replay, failed long-gap validation

Known bright-line test case from [Dai et al., §3.1 and table 2](https://arxiv.org/html/2407.21167v1). Sectors 16 and 56 supply distinct official SPOC 120-s products. This is a known-target benchmark, not an untargeted discovery. No published period or epoch was fed to BLS or the holdout/control checks. Before analyzing the products the search was scoped to 0.20–0.35 d and the shifted control to a half-period. The replay uses 16,384 grid coordinates and needs no production scheduling/candidate changes. The published period is printed only as a **post hoc** diagnostic.

Reproduce from repository root with `python3 repair_audit/planet_hunter/replay-toi6255.py /tmp/toi6255` (JDK and kotlinc). The script rechecks the SHA-256 of both MAST products; the engine's actual parser also checks FITS structure, header identity and integrity. Extracts JVM-only production FITS/detrend/BLS methods and the production sector validator; no Android runtime or production end-to-end search claimed.

| Sector | Retained rows | Valid time interval (BTJD) | Use |
|---|---:|---|---|
| 16 | 13,777 of 17,765 | 1738.656455–1761.599264 | Blind weighted BLS |
| 56 | 19,325 of 20,079 | 2825.261441–2853.141926 | Fixed discovery-period/epoch/duration/depth test |

Native-cadence PDCSAP, QUALITY=0. Sector 16: period 0.2381906352426 d, epoch 1738.7113506049 BTJD, BLS SDE 14.35977, depth 637.97 ppm, duration 18.7575 min, 3 individually supported epochs. Sector 56: **0/112** supported at prediction, strongest built-in off-phase count 1 (25/50/75%: 0/114, 1/113, 1/115); status **CONTROL_ALERT**. Predeclared 50%-phase negative control returned 1/113, consistent with the production 50% control but not an independent experiment or a false alarm rate.

Median sample separation = 1087.38985 d. Relative to the published P 0.23818244 d the blind period is +0.708 s; its linear propagation over the median gap gives approximately +53.88 min period-only drift. At the reference epoch, the blind epoch is about −1.63 min early; nominal drift relative to the published solution near the middle of the later sector is therefore +52 min. Even the half-grid spacing alone could contribute ~26.74 min over that baseline, greater than the fitted 18.76 min full duration. These are geometric comparisons, not confidence intervals and do not establish that grid resolution is the sole source of error. The published multi-observation ephemeris is not a valid substitution for the frozen blind validation.

**Conclusion:** period recovered in the discovery sector; failed independent recovery at fixed ephemeris. No new detection, threshold adjustment, FAP or broader sub-0.35 d claim.
