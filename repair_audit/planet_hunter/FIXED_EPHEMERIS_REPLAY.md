# Fixed catalogue ephemerides, independent FITS files

This is a diagnostic on known targets; no archive ephemeris is passed to the
blind production route. There is no holdout refit, threshold change, new alert,
or FAP claim. Native/grouped treatments of one product share samples, and
different cadence products of one sector are not independent observations.

Run on the source's compiled production FITS/detrending/holdout mathematics:

    python3 repair_audit/planet_hunter/replay-fixed-ephemerides.py /tmp/hfixed --kotlinc /path/to/kotlinc

The frozen manifest specifies **ten** SHA-pinned archived MAST FITS files and
prior epochs, periods, depths, durations. FITS headers must match the target,
sector, native cadence and PDCSAP quality policy. Both grouped and native
processing use the exact same prior. The helper also predicts at a predeclared
+1/8-cycle shift and logs the ordinary +1/4, +1/2, +3/4 control hit maximum.
None of these overlapping control trials is a statistical null population.

## Provenance and time coordinates

- [Pi Mensae c](https://exoplanetarchive.ipac.caltech.edu/overview/pi%20Men%20c)
  and [LHS 3844 b](https://exoplanetarchive.ipac.caltech.edu/overview/LHS%203844%20b):
  NASA PSCompPars with BJD transit epochs; subtract 2,457,000 for BTJD.
  PSCompPars composite fields can have different underlying sources.
- [Kepler-785 b](https://exoplanetarchive.ipac.caltech.edu/overview/Kepler-785):
  query the native NASA Q1–Q17 DR24 KOI table for K01176.01.
  The original `koi_time0bk` uses BJD minus 2,454,833.0, according to
  [NASA's KOI column definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_kepcandidate_columns.html);
  subtract another 2,167 for BTJD. Do not silently interpret the generic JD
  label in PSCompPars as an observer UTC timescale.
- Reported time scales are `quoted epoch uncertainty + abs(cycle distance)
  × quoted period uncertainty`. They are sums of marginal error magnitudes
  for scale only; **not** confidence limits, no covariance or transit-timing
  variation model inferred. Published uncertainty does not exhaust each
  ephemeris's possible systematic history.

The exact query results are stored in `fixed-ephemeris-sources.json` (NASA TAP).

## Results and limit of each diagnosis

- **LHS 3844 b:** archive ephemeris on the independent S102 finds 46/46 in both
  grouped and native 20 s products, with zero standard and +1/8-cycle
  controls. The blind S101 fit previously transferred only 41/46 at native
  20 s. The same S102 photometry supports the archived prediction, so missing
  20 s products or an intrinsically inadequate 20 s cadence are not explanations.
  This changes period, epoch, depth and duration jointly; it does not isolate
  which blind fitted parameter caused the difference. Native S101 itself
  supports 44/46 at fixed 20 s and 37/46 at fixed 120 s. Coverage remains
  sector- and method-specific.
- **Pi Mensae c:** fixed native S28 finds all 4/4 at both cadences. The 20 s
  output remains CONTROL_ALERT (one standard off-phase hit); 120 s is
  REPEATED (zero). A plausible known signal and a control hit coexist at 20 s.
  This does not justify removing control checks or treating the control hit
  as a particular physical contaminant without additional evidence.
- **Kepler-785 b:** prior S41 prediction finds only 1/12 at grouped and native
  120 s, standard and +1/8 controls zero. The earlier blind ephemeris found
  0/12. Thus applying the archived period/epoch/depth/duration does not recover
  repeatability here. The data do not establish which of detrending, crowding,
  model mismatch, TESS photometry, or long-term ephemeris history is responsible.
  The result is not a new verdict on the planet catalogue classification.

Use `fixed-ephemeris-results.tsv` for all 20 real-data replay rows. A separate
future plan could perturb one parameter at a time on disjoint data with frozen
rules; these diagnostics are deliberately not a mechanism to fit away misses.

## Parameter-isolation diagnostic

Reproducing the blind A fit on the same pair, anchor both ephemerides to the
same cycle near A's midpoint, then swap one input at a time (or a named block)
without touching B data or maximizing B support. Rerun with
`--parameter-swap`. Alternate evaluations share the same B samples and are
not independent tests.

For the native 20 s LHS pair, blind P = 0.46283279278 d and archive
P = 0.462929709 d differ by 8.37 seconds per cycle. Blind 41/46 becomes
45/46 with the epoch change alone, 46/46 REPEATED with the period change
alone, and stays 41/46 when changing the shape pair (depth and duration).
All these comparisons have zero standard control hits. Thus the published
period is sufficient to explain improved repeatability in this particular
frozen parameter substitution; it does not license a retimed blind alert.
Kepler-785's period substitution remains 0/12. Different in-window choices
do not establish its physical explanation.

For the same Pi Mensae sectors, [Huber et al., §3.1](https://arxiv.org/html/2108.09109#S3.SS1)
reported twice the expected scatter for standard SPOC S27 photometry and
improved their custom light curve most by enlarging the photometric aperture
to include saturated pixels. This is a plausible contributor to the failed
blind search, not a causal demonstration from SINTESYS. Their pipeline and
inputs differ from the standard PDCSAP replay here. The S28 20 s control
hit remains even when the catalog timing is fixed.
