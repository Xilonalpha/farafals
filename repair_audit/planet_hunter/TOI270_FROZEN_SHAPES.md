# TOI-270 three-planet fixed-shape check on later TESS observations

This research replay tests historical timing/shape transfer, not detection. Before opening the later flux, select the first two later official SPOC native-120 s light curves listed by MAST (sectors 30 and 32), three planet tuples from [Günther et al. 2019, Supplementary Figure 4](https://arxiv.org/pdf/1903.06107#page=29), and fixed phase controls at ±0.32 day. The discovery paper used TESS sectors 3–5 plus its contemporary follow-up. Neither holdout sector enters those priors or any fitting of timing, duration, inclination, radius, or transit depth.

The projection assumes circular short-duration crossings, common sky-plane chord direction (the node angles are not determined by the source marginals), quadratic limb darkening with the existing study coefficients 0.3/0.2, and finite 120 s exposures averaged by quadrature. It uses the existing angular-annulus union implementation; this is not a full dynamical or posterior predictive reproduction of the published fit. The local baseline line connects median flux around each forecast in sidebands ±0.12–0.26 day after masking all nominal forecast windows and the active shifted window. Each side and the event need ≥8 samples. We compare the fixed model to one omitting the target planet on identical cadences, with all other foreground silhouettes unchanged. Positive `delta_wss` means the fixed template reduced weighted squared residuals. The descriptive conditional scale is reported separately (not applied to improve the model). Correlated flux, uncertain timings and shape, shared targets, sideband estimation and incomplete coverage mean neither statistic is a calibrated probability or FAP.

| Sector | Accepted native rows | Planet | Usable nominal events | Events improved | Aggregate delta_wss | Conditional scale |
|---|---:|---|---:|---:|---:|---:|
| 30 | 16,436 | b | 7 | 6 | +96.16 | 0.842 |
| 30 | 16,436 | c | 4 | 0 | −1,061.49 | 0.114 |
| 30 | 16,436 | d | 2 | 2 | +100.63 | 0.591 |
| 32 | 17,608 | b | 6 | 3 | +40.69 | 0.673 |
| 32 | 17,608 | c | 5 | 0 | −1,265.66 | 0.134 |
| 32 | 17,608 | d | 2 | 2 | +124.90 | 0.614 |

All 12 sector/planet shifted aggregates worsened the fixed prediction relative to omitting the target. Planet c's historical fixed template worsened every usable nominal window; that is a failed transfer in this test, not a recentered recovery, a null planet verdict, or proof of the cause of the mismatch. None of the nominal windows contains simultaneous predicted occultations in the retained cadences. Shifted controls in S32 contain two sets of seven samples where the artificial shift predicts a temporal coincidence; those are not real coincident events. Fitting a real overlap or establishing sensitivity to a weak planet remains open.

```
python3 -m pip install numpy astropy
python3 repair_audit/planet_hunter/replay-toi270-frozen-shapes.py /tmp/toi270
```

The runner validates bytes against pinned official MAST SHA-256, computes HDU checksums on raw padded file bytes, requires BTJD (TDB) and native cadence, and replays the six existing union geometry controls before the authentic observations. The script was run to completion on both products; no Android runtime or blind survey was tested. No new detection, threshold adjustment, FAP, or production activation.
