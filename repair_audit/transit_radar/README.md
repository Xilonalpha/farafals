# Transit radar / alert / export time integrity

Baseline: `72f39c78b9f9ff460f9fa2a6df1a7f3bbf1ea6e7`. This is a
curated transit-planning audit, not a Hunter discovery or a FAP calibration.

## Confirmed defects and changes

- **SCI-1146:** a non-finite duration previously became exactly zero, and zero
  produced a computed ingress. Nonpositive, unknown, and physically invalid
  durations (duration not shorter than the period) now produce no window.
  The UI shows an explicit unavailable state; the text export uses
  “unavailable”; the notification path rejects incomplete predictions.
- **SCI-1147:** when the target direction was unavailable the app compared
  BTJD against JD(TT)−2,457,000. It now withholds the prediction instead.
  A provided nonfinite test/override clock is not silently replaced by wall
  time. The existing approximate observer-clock model still uses a
  heliocentric light-time correction as an approximation to barycentric time.
  It is not a validated JPL ephemeris and does not model an individual site's
  light-time correction. The UI distinguishes a predicted open window from a
  live photometric detection.
- **SCI-1150:** sexagesimal input now requires an entire decimal, colon, token,
  or documented unit form. Signed declination including negative zero,
  wrap at 24 h, and pole limits are checked. The curated GoTo caller uses the
  same validated direction and explicitly converts decimal RA degrees to
  RA hours before the existing mount service. No physical mount command
  was executed in this audit.
- **SCI-1148, open beyond this change:** the curated published marginal
  uncertainties are quoted as such. Their covariance is not available in
  the queried rows; no extrapolated confidence interval, calibrated error
  bar or contemporaneous transit confirmation is displayed.
- **SCI-1149, bounded:** the UI now labels equipment advice as a heuristic,
  not a sensitivity assessment. Magnitude and depth alone do not account for
  instrument throughput, cadence, sky conditions, or correlated noise.

## NASA catalogue evidence

Frozen public NASA Exoplanet Archive TAP JSON responses acquired on
2026-12-21 UTC, `ps` for the two confirmed planets, `toi` for the candidate.
Each `ps` query selected `pl_name,tic_id,ra,dec,sy_vmag,pl_orbper,
pl_orbpererr1,pl_orbpererr2,pl_tranmid,pl_tranmiderr1,pl_tranmiderr2,
pl_tsystemref,pl_trandur,pl_trandep,pl_refname` with its exact `pl_name`.
The TOI query selected `tid,toi,tfopwg_disp,ra,dec,st_tmag,pl_tranmid,
pl_tranmiderr1,pl_tranmiderr2,pl_orbper,pl_orbpererr1,pl_orbpererr2,
pl_trandurh,pl_trandep,rowupdate` with `toi=1895.01`.
Preserved full projected responses, including rejected solutions, are listed
by SHA-256 in `SHA256SUMS`.

- **TOI-700 e:** the old period belonged to Pass et al. (2026), while its
  label and quoted errors referred to Gilbert et al. (2023); its T0 did not
  match the Gilbert row. Use the single Gilbert et al. solution marked
  BJD-TDB: P=27.80978 d, T0=2458964.8112, duration=2.777 h. Its depth
  is unavailable in that archive row, not substituted with a different
  solution's depth.
- **TOI-1231 b:** use the Burt et al. solution marked BJD-TDB:
  P=24.245586 d, T0=2458685.1163, duration=3.24 h, depth
  0.492% = 4920 ppm.
- **TOI-1895.01:** the candidate remains visible. The TOI table documents
  its epoch as BJD, not explicitly TDB. The app preserves the source and
  gives no countdown or alert based on this row. Its published 5.0652033 h
  and 4627.3105593 ppm remain visible where applicable. TESS Tmag is not
  relabeled as Johnson V.

Primary references: [TESS data products specification](https://ntrs.nasa.gov/api/citations/20205008729/downloads/EXP-TESS-ARC-ICD-TM-0014-Rev-F_v2.pdf),
[NASA PS columns](https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html),
[NASA TOI columns](https://exoplanetarchive.ipac.caltech.edu/docs/API_TOI_columns.html),
[Gilbert et al.](https://doi.org/10.3847/2041-8213/acb599),
[Burt et al.](https://doi.org/10.3847/1538-3881/ac0432),
[Eastman et al.](https://doi.org/10.1086/655938).

## Reproduction and limits

From the repository root: `python3 -B repair_audit/transit_radar/verify-snapshot.py`.
Run `TransitRadarTimeIntegrityTest`, `TransitAlertAstrometryTest`,
`TransitAlertPolicyTest` and the curated repository test in
`ScientificIntegrityAuditTest`. The timing integrity test's synthetic
ephemerides are software regression controls, not astronomical observations.
An independent geocentric comparison can be reproduced by compiling the
unmodified AstrometryEngine and current TransitSkyRadarEngine with
`ClockProbe.kt`, then piping its TSV into `compare-clock.py` in a Python
environment with Astropy 8.0.3. The 1,095 sample clock discrepancies are
diagnostic only: they are not a worst-case bound or an orbital error bar.
