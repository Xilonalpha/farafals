# Finite paired <100-ppm injection/recovery pilot

**Nine real MAST FITS; the transits added for this experiment are synthetic.** Inputs are the exact pinned 120-s SPOC products from the earlier six-target control panel. Three target strata retained: published strong planet WASP-18 (2,3→29), pulsating eclipsing binary TIC 309658221 (1,2→3), and active-star Proxima Cen (11,12→38). Testing a fake transit on real stellar/instrument noise is not evidence that the underlying observation contains a planet. These three hand-selected hosts are not a population or adjudicated nulls; no completeness or false-alarm probability is calculated. No Android scientific changes or runtime activation.

## Frozen protocol

* Inject one box-like transit with a symmetric trapezoid, each ingress/egress 20% of a 0.036-day (51.84-minute) total duration, integrated over each 120-s cadence. Multiply flux by the relative response and preserve archived uncertainties: the real alternative detector noise is unknown. This is post-SPOC PDCSAP flux-level research, not pixel injection, independent instrument confirmation, or a test of whether PDC would suppress the signal. Distinguish NASA's [flux-level injection protocol](https://ntrs.nasa.gov/citations/20170009551) from its [pixel-level recovery](https://ntrs.nasa.gov/citations/20170009553) and from the robust transit-search study in [Hippke & Heller](https://arxiv.org/abs/1901.02015).
* For each host use the one predeclared period and phase in the script, with epoch relative to its first discovery cadence. Evaluate 0 (unchanged pairing background), 75 and 600 ppm, the same injected timing across depths and arms. Existing astrophysical signals, cadence gaps and noise are kept. Amplitudes are paired interventions, not independent samples.
* Blind-fit every variant on discovery A+B with Astropy BLS and pinned upstream TLS, each on raw and per-sector Wōtan-biweight discovery preprocessing. Use the same common 0.900–0.965-day period band, no exact injected period/phase input to either search. BLS uses fixed durations 0.028/0.036/0.048 d and TLS uses native duration/period sampling with the previous fixed solar template. Wōtan settings unchanged for these fixed durations. A/B estimates are frozen before the third FITS's flux is read.
* Identify an injected ephemeris only when the absolute center offset from the matching injected cycle is less than half the true duration at both ends of each discovery sector. Apply the same rule to the two endpoints of the independent observation window **after** the discovery match. This deterministic identity rule is not an app gate or statistical confidence claim. The narrow band excludes global harmonic alternatives; these results do not measure unrestricted search completeness.
* Distinguish a wrong peak from absent photometric input: at the returned candidate parameters **and separately** at the known injection timing, compare signed matched depths on injected holdout versus the same unchanged holdout. The injection-timing value is a transfer check only; it is not blind recovery. Record fixed phase-shift diagnostics without tuning or switching arms after looking at results. No formal score is a probability or calibrated sigma.

## Reproduce

From repository root, exact Python dependencies as in `reference-tls-wotan-requirements.txt`:

```sh
python3 repair_audit/planet_hunter/replay-weak-paired-injections.py /tmp/local-fits --self-test
python3 repair_audit/planet_hunter/replay-weak-paired-injections.py /tmp/local-fits > rerun.tsv
cmp rerun.tsv repair_audit/planet_hunter/weak-paired-injection-results.tsv
```

Cold Numba JIT may take a minute. Runtime uses one numerical thread. The test inherits the pinned production-independent AstroPy FITS reader and verifies each FITS checksum, TIC, sector, time scale, cadence and SHA-256. This is a reference sensitivity experiment, not the Kotlin detector or its full gate, an Android run, or a release test.

## Observed outcomes (fixed 36-row pilot)

| Target | 75 ppm: matched discovery / holdout arms | 600 ppm: matched discovery / holdout arms | True-phase held-out gain, 75 / 600 ppm |
|---|---|---|---|
| WASP-18 b host | 0/4 / 0/4 | 0/4 / 0/4 | 75.009 / 600.069 ppm |
| Pulsating EB TIC 309658221 | 0/4 / 0/4 | 0/4 / 0/4 | 74.981 / 599.850 ppm |
| Active Proxima Cen | 0/4 / 0/4 | 4/4 / 0/4 | 75.001 / 600.009 ppm |

At 75 ppm, every arm retained its zero-injection winning period on all three discovery pairs. The held-out transfer assay at the **known** timing found the injected amplitude essentially intact; blind period/phase selection, not loss of the artificial signal in the held-out input, was the demonstrated blocker. This does not isolate whether a different discovery preprocessing model would improve blind recovery.

The stronger 600-ppm Proxima injection produced matches in both discovery sectors, with a maximum injected-center error of 4.998 minutes for BLS and 7.467 minutes for TLS in both preprocessing arms, but 140.811 and 181.223 minutes respectively on the late sector S38 (tolerance: 25.92 minutes). Neither blind prediction aligned with the holdout despite the known-timing +600.009 ppm transfer check; do not broaden the holdout timing windows to call it recovery. WASP-18 and the EB retained non-injected peaks at both depths. These particular arms and templates gave no usable independent recovery below 100 ppm and are not enough to estimate a general sensitivity curve.

All four arms completed and the complete row-level artifact is `weak-paired-injection-results.tsv`. The standalone synthetic test including upstream BLS/TLS/Wōtan and preservation of zero-injection photometry passed.
