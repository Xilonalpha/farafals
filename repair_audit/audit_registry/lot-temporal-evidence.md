# SCI: source timing, TTV, and orbital catalogue identity
Baseline `eb0a3450d381ba9ce6350c820f1f09fd33c47683`; integration-rc123 only.
This is a scoped continuation, not a finished scientific or release audit.

- **Investigation metadata (1097–1100).** Room v11→v12 adds optional explicit
  timestamp role, frame, reported uncertainty and retrieval time. Raw
  historic values stay available; a date or marker in a legacy description
  is not positive proof. Legacy rows remain unknown rather than being
  backfilled by guessing. Source producers distinguish model validity,
  predicted, bibliographic, aggregated, catalogue and actual observed event
  times. Geospatial consumers only use explicitly typed frames. Unknown
  uncertainty stays null at the persistence boundary; a legacy numeric
  compatibility column does not mean zero error. Unknown severity no longer
  appears medium. [USGS GeoJSON](https://earthquake.usgs.gov/earthquakes/feed/v1.0/geojson.php)
  and [RFC 7946](https://www.rfc-editor.org/rfc/rfc7946) ground the physical
  source-time and geographic distinction. The legacy timestamp is:
  retained, not an asserted UTC observation.
- **Terra (1105–1110).** Apply official per-product timezone and requested
  geometry/proximity logic. [NASA EONET](https://eonet.gsfc.nasa.gov/docs/v3)
  can return historical geometries for events that overlap the requested
  window. Replay retrieved 616 matching events; 13 events also had an older
  geometry. [Open-Meteo Marine](https://open-meteo.com/en/docs/marine-weather-api)
  is model output, not station measurement; a real reply used 900 s sampling
  and a plausible model grid. Correctly withhold NOAA RTSW from that path
  when offset is absent and convention unproven; do not generalize the verified
  [NOAA Kp product](https://www.swpc.noaa.gov/products/planetary-k-index) to
  other feeds. USGS analysis cap not removed or called global coverage.
  13 focused JVM tests and official replay; legacy marine caller still has a
  separate contract and is not certified by those tests.
- **TTV (1156/1158/1159).** Estimate trend and oscillation jointly at each
  trial via weighted projection. Validate on a synthetic unevenly sampled,
  unequal-uncertainty fixture only. Report search-induced delta chi-square
  descriptively; it is not a calibrated false-alarm probability. The period
  grid and approximate null linear-ephemeris statistic retain their limits.
  See [Baluev 2009](https://academic.oup.com/mnras/article/395/3/1541/999684)
  for why a scanned periodogram needs a separate statistical treatment.
- **Catalogue (952/953/955).** Preserve time-role/uncertainty and table-source
  metadata from [NASA TOI](https://exoplanetarchive.ipac.caltech.edu/docs/API_TOI_columns.html)
  and [NASA planetary systems](https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html).
  Do not invent a TOI time scale or use a near period plus TIC to merge
  separate records. Keep textual archive TOI keys exact, without making TIC
  unique to one signal. Both bounded/indexed and in-memory merge paths keep
  different source records distinct; nine focused JVM tests. Direct-imaging
  effective-temperature provenance (954) is intentionally still open.

No new FAP, module, release, signature or publication. Android execution,
hardware testing and external observation revalidation remain separate.

## Additional independent replays

- NASA TAP HTTP 200 on the exact new field projections: PSCompPars for
  TOI-270 b returned `pl_tranmid=2458461.01464`, reference label `BJD`, and
  asymmetric epoch errors +0.00084/−0.00093 d. TOI TIC 259377017 returned
  three literal keys (`270.01`, `270.02`, `270.03`) with timing errors.
  Neither this metadata nor a time-reference label of just `BJD` proves
  the two ephemerides are aligned.
- The production TTV diagnostic and an independently solved full weighted
  design matrix (NumPy SVD) agree on 64 usable published Kepler-9 b timing
  measurements from the pinned Holczer et al. table: trial superperiod
  1351.519556091345 d, amplitude 524.371346316783 min, descriptive Δχ²
  8838910.189437. This is a fixed exploratory grid diagnostic, not a
  confirmed companion, measured mass, or calibrated alarm probability.
  [Holczer et al. 2016](https://doi.org/10.3847/0067-0049/225/1/9).
  See `repair_audit/temporal/Kepler9JointTimingReplay.kt` and
  `repair_audit/temporal/kepler9-joint-reference.py`. Compile the Kotlin
  replay with production `TtvInversionEngine`, model, and physics helpers
  on the classpath, provide the checked-in table as the single argument,
  and pass its diagnostic stdout file as the optional second argument to
  the Python reference to enforce agreement.
