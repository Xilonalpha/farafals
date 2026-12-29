# Bounded sensitivity and original-method repair checkpoint

Applied predecessor: 285961744dc261dd94a4a2e1d96c96d1c479a9c0.
The GitHub branch was verified to point to this exact commit after native
approval, with main unchanged cf37cc0259ca08e5eaee51667a93626850376503.
CI on 2859617: APK 51140499284; real Android Hunter 51140499060; residual
51140499092; instrumentation 51140499061; engineering 51140499664; WASP
51140499198; visual 51140499038. No new APK or scientific acceptance
is claimed until actual successful artifacts are verified.

## Original GERBLS stage cadence corrected
gerbls-stage-cadence-fix/ contains the tested patch, upstream MIT license,
source revision and reproducible evidence. It propagates the actual
downsampling-stage cadence tau to the result phase/duration conversions;
the first base-bin edge and period/grid/score calculations are not changed.
Full original upstream suite including a synthetic regression: 4/4
patched tests pass. Original new test fails with midpoint error 1.1393 days.
14/14 exact real FITS acquired and SHA-verified, 21 frozen A/B outcomes
(three arms). Default-patched restores HAT-P-59 b 0/6 to 6/6 and WASP-58 b
0/5 to 5/5 held-out support. All seven original versus patched periods,
scores, depths and grid hashes unchanged. Three weak planets remain
unrecovered. Both known EBs pass the scoped corrected B/morphology/alias
checks. Therefore this is a verified source correction, NOT justification
to integrate GERBLS as promotion engine. Original downsample-disabled
comparator is retained. Host runtime 0.732–0.933 s patched vs
2.782–3.591 s no-downsampling; not a mobile benchmark.

## Direct sensitivity test, not forced recovery
weak-injection-sensitivity/: 24 original TESS FITS products, exact SHA and
bytes, two A/two B sectors per host on historical seven weak signals.
418,301 accepted original cadences total (216,138 A, 202,163 B).
6 original no-injection controls plus 28 explicitly artificial injection
arms: seven catalogued Kepler-band signals, two pre-fixed phases per
signal, nominal and three times nominal depth. Native measured errors
and times retained; exposure-averaged trapezoids. No orbital reference
input to the blind A grid, 34 grids of 4096 periods (139,264 trials);
A results sealed before B. Original Kotlin numerical path, not full worker
or a reference TLS rerun; same admission and fixed B logic.

* Nominal depth: 0/14 correct period+phase in A; zero full numerical pass.
* Threefold depth: 4/14 correct A timing, 3/14 also A admission; two
  correct A+B timing associations, none pass complete B repetition.
* The four A matches all belong to Kepler-444 b/c sharing a host.
* All six unmodified controls fail A admission and B repeat.
* Even exact artificial timing on B does not satisfy all-covered repetition.
  On threefold Kepler-444 c, exact phase supports 6/12, 7/12; A-estimated
  ephemerides drift and support 0/12. Both low per-event signal and
  extrapolation contribute. These observations are not proof of universal
  undetectability.

Arms share hosts/FITS and are not independent population samples; no
binomial arm-level intervals interpreted as general sensitivity or FAP.
Do not spend additional trials forcing detection on these same insufficient
observations. New genuinely distinct data or prospectively validated
method required. Original TLS and original GERBLS already tested separately
on real TESS inputs; no superiority at a calibrated common false-alarm rate.

## External calibration
NASA ExoMiner++ documented a complete labelled SPOC catalogue:
https://doi.org/10.5281/zenodo.15466292, version record 15466293.
The published NTP category contains 39,009 automatically triaged TCEs;
stellar variability and instrument noise are not independently adjudicated
true observational nulls. Exact complete CSV was attempted through Zenodo
file and API endpoints, both HTTP403. No cohort falsely claimed or
download supplied from an unofficial derivative. Even if accessible, the
NTP-only endpoint is an external artifact/event challenge, not complete
target-level FAP. Prospective population calibration must sample eligible
target-observation blocks before selection, keep no-signal blocks, record
all incomplete searches, adjudicate false artifact/astrophysical/nearby
events independently, and account for TIC/sector/CCD sharing. FAP, FPP,
NFPP remain separate unavailable quantities. Existing 360 orbit-swapped
study and original TRICERATOPS log arithmetic/Monte Carlo evidence retained.

## Existing mono evidence conservation
mono-unresolved/ fixes a separate observed source-path loss: zero/multi
single-dip screens previously existed only in overwritten last summaries.
Existing durable unpromoted archive and CSV/JSON now conserve them without
inferring period or adjudicating nulls. 33/33 focused JVM tests pass;
Android runtime revalidation required. No new detector or module.

## Reusing the existing eccentric-binary discriminator

eccentric-eb-secondary/ reproduces all four exact original Kepler FITS for
known eccentric EB KIC8111622. At the TLS-frozen ephemeris the already
implemented Kotlin secondary model-shift locates phase 0.1831188667601
from A only; B at that exact fixed phase measures 25,748 ppm (Q5 26,692;
Q6 24,934), unlike a half-phase check. Original DAVE C++ separately
locates A phase 0.1826544 / 23,957ppm; its B re-search phase 0.1829228 /
26,198ppm is descriptive and not independent fixed-ephemeris confirmation.
Published orbital study https://arxiv.org/abs/1801.06068 Table 1 phase
0.183, depth 0.028 and Table 3 eccentricity e=0.533(2). Frozen slightly
wrong Kotlin BLS ephemeris instead ranks phase .0078125 (likely primary
leakage); no universal veto can be derived. This is a real example of
existing model-shift capability, not a population-wide discrimination
rate. The current native first-pass review now computes this exact same
secondary diagnostic once BEFORE any unrelated Wotan/reference alignment
can return early, and reuses the A-selected phase for conditional fits.
Previously reference-trend availability could suppress this receipt and
the same search was repeated twice. No numerical algorithm, threshold,
promotion or FAP was changed. Android source wiring still requires CI.
