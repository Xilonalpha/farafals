# Upstream circumbinary solver and timing component audit

**Research only.** No Android linking, FAP inference, production search, thresholds,
alerting, or new astrophysical claim is enabled. Numerical agreement and recovery
of independently observed transit centers are deliberately separate.

## Software identity and license

- [REBOUND upstream](https://github.com/hannorein/rebound/tree/1509463f3e5802807e69dfd7db23ff4309c56909)
  IAS15 v4.4.11 (embedded revision `1509463f3e5802807e69dfd7db23ff4309c56909`).
  The official CPython 3.12 Linux x86_64 [PyPI distribution](https://pypi.org/project/rebound/4.4.11/)
  wheel SHA-256 is `9b75b76483e70988901c5d19045a7e2d5a1de1537af2bf7d2d90023d327cd6a3`.
  [IAS15 C notice](https://github.com/hannorein/rebound/blob/1509463f3e5802807e69dfd7db23ff4309c56909/src/integrator_ias15.c)
  states GPL version 3 or later. This local research replay installs upstream
  separately; neither upstream source nor binaries are copied into SINTESYS.
- The [2021 STANLEY paper](https://doi.org/10.3847/1538-3881/abeab1)
  describes a Kepler SAP fit/search. An [author-linked public MIT release](https://github.com/TKleanthousT/stanley_cbp)
  exists; it is a later extended implementation, not necessarily the exact
  2021 software, inputs, detrending or search grid. The [v0.2.8 wheel](https://pypi.org/project/stanley-cbp/0.2.8/)
  is SHA-256 `89686e4fa46ff2d1704e5fad56fe13aa35f310e495911d7a8dca993d2a3569ed`.
  Our unmodified upstream function is `TransitTiming_nbody_lite` in
  `Stanley_TransitTiming.py`, pin recorded and verified by the driver.
  This MIT metadata does not relicense its GPL dependency.
- [Kostov et al. 2020, §4 and Tables 5–6](https://doi.org/10.3847/1538-3881/ab8a48)
  provides epochs, inputs and transit forecasts, and specifies an ELC
  photodynamical fit using TESS (including their custom eleanor extraction)
  and CORALIE/HARPS radial velocities. Its model includes GR, tides, and
  solar/planet-disk photometry, not just point masses. A separate [author
  Cyg X-1 ELC distribution](https://github.com/bersavosh/CygX-1_JMJ2021)
  is not the exact TOI-1338 code/configuration; a fitting kit and source
  license specific to the TOI-1338 run were not verified in the paper or
  supplements examined. No substitute code is presented as the original ELC.
  The later [Wang & Liu 2024](https://doi.org/10.3847/1538-3881/ad4a60)
  timing table is an observed comparison, not input to the frozen forecast.

## Numerical controls on the unchanged inputs

Reintegrating the existing initial conditions with physical masses in AU,
days and solar masses independently validates the point-mass integration.
The circular analytic control's position error was (1.77\times10^{-17}) AU.
The two IAS15 resolution runs used .125/.0625 d detection brackets (Kepler),
.25/.125 d (TESS), and tolerances (10^{-9}/10^{-12}); min separation is
rooted within each bracket, then checked for foreground and disk overlap.
Maximum IAS15 versus earlier DOP853 center difference: 0.01074 s for
Kepler-47 b, 0.00259 s for c and 0.000066 s for TOI-1338 b. This controls
solver error, not model uncertainty.

- **Kepler-47:** Q1–Q12 model inputs remain frozen. All five Q13–Q17 long-
  cadence observations passed the existing MAST FITS SHA and header gate.
  Coverage counts are not flux measurements. Observed late events are still
  151–357 min early (b, five) and 30.27 min late (c, one); all six differences
  exceed the published single-event timing uncertainty without including
  model covariance. Kepler-47 d was not part of the frozen 2012 model.
- **TOI-1338:** three pinned native 120 s MAST FITS were independently
  re-fetched and replayed through the original research harness extracting
  the production Kotlin FITS parser. The S6 and S10 in-fit diagnostic dips
  are +2,369 and +2,869 ppm. At the frozen S27 center 2049.686906 BTJD,
  the result is −239 ppm. Published S27 mid-transit 2049.9515±0.0034 BTJD
  is **6.35 h later**, outside the 7.91 h full window. Post-hoc centering
  gives +2,359 ppm and is not recovery. An off-window check overlaps a
  primary eclipse; no false-alarm rate can be inferred.

## What was executed from STANLEY

The v0.2.8 upstream **timing component** took the prescribed starting
states (no late flux), rotated so +y denotes foreground and converted to
seconds/metres. It evolves two active stellar masses, places an approximate
central transit by x crossing, and uses three-cadence bisection widths.
It neither applies the independent physical disk-overlap check nor runs
detrending, planet orbital search, photometric stacking, or the full
published veto chain in this comparison. The driver reports upstream
crossings beyond the specified end and does not score them.

- Kepler-47 b/c: 9/9 frozen geometric reference crossings associated;
  differences ≤30.18 min in b and ≤16.52 min in c. STANLEY precision
  stopping width is 88.2 min here (three 29.4-min exposure intervals).
  This does not resolve the observed holdout misses.
- TOI-1338: 8/8 upstream crossings associate to the independent **massless**
  IAS15 geometry within at most 3.04 min; 0/8 are within ±0.2 d of the
  distinct **finite-mass** reference. Finite-mass omission in this control
  moves the S27 center ~9.47 h later. This explains the two forward models'
  numerical disagreement for these exact inputs, not the physical cause
  of the measured error. The massless check is a diagnostic on the same
  inputs, not an alternative accepted forecast or a detection at S27.

## Reproduce / outstanding acceptance

Keep observed and benchmark files separately. Setup requires Python 3.12,
NumPy 2.3.5, SciPy 1.17.0, matplotlib and the above two pinned wheel versions
(install upstream separately). Use the five Kepler URLs in
`KEPLER47_PHYSICAL_FORECAST.md`; `replay-toi1338-timing.py` fetches/validates
the three TESS products itself when not cached:

```sh
python ias15_frozen_replay.py /tmp/kepler-fits > /tmp/ias15.json
MPLBACKEND=Agg python stanley-upstream-timing.py /tmp/ias15.json > /tmp/stanley-timing.json
python replay-toi1338-timing.py /tmp/toi1338 --ias15-report /tmp/ias15.json --kotlinc /path/to/kotlinc
```

Receipts: `evidence/upstream-circumbinary/`. No upstream source is vendored.
Production acceptance still requires (i) documented authorization and exact
code/configuration (or an explicitly different licensed photodynamical
pipeline), (ii) preregistered early-only raw photometry and RV fit with finite
masses, joint uncertainty, occultation/exposure integration and reproducible
likelihood, (iii) fully executed original/modern search separately identified,
(iv) unretuned scoring on later observations and known controls and
(v) separate Android/licensing review. Results above do not meet that bar.

### Additional modern-release entry-point check

The full dependency stack for current STANLEY v0.2.8 installed and the
upstream search, detrending and plotting entry modules imported. Lightkurve
2.6.0 read the eight exact pinned products with SAP and the hard-quality
mask: 4,144 / 4,192 / 4,287 / 3,450 / 1,246 rows (Kepler BKJD/TDB) and
14,452 / 12,623 / 16,569 (TESS BTJD/TDB). This is an input-compatibility
smoke test, not the full search or evidence that these exact filtered SAP
cadences are interchangeable with the Kotlin PDCSAP analysis. Both executed
timing receipts were regenerated byte-for-byte. The Cyg X-1 ELC repository
returned 404 for its license endpoint; it should not be treated as a licensed
TOI-1338 modeling dependency.
