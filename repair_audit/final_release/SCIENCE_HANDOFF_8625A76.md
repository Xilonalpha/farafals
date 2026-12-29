# Exact-source science handoff from 8625a76

These are scoped replays, not a population-wide validation or permission to
enable a local false-alarm probability.

| Check | Executed evidence | Remaining gap |
|---|---|---|
| Official TESS SPOC DVR | Actual Kotlin importer, negative identity/sentinel controls, and two SHA-pinned XML products from MAST. Sector 12 TCE 1 retained the exact archive value; sectors 1–13 TCE 1's archive sentinel zero remained unavailable; TCE 2 retained the exact value. Output digest `cfb1628f4ca04bf04d0e9c4974180d42241583bd13e77908d11c5ec39904c3be`. See [the archive method and reproduction](../dv_archive/OFFICIAL_SPOC_BOOTSTRAP.md). | The official value applies only to its archived TCE. A calibrated SINTESYS candidate or survey FAP is not available; the TESS selection/null assumptions have not been independently validated for the local search. |
| Fixed ephemeris | 20 rows from 10 SHA-pinned real MAST FITS reproduced [the existing results](../planet_hunter/fixed-ephemeris-results.tsv) byte for byte, SHA-256 `29c005aec2a48302b6bfd437f244e4ede09bb82663d542100761dd8b0b861a31`. LHS 3844 b: 46/46 at 20 s under the fixed ephemeris; π Mensae c: 4/4 at 20 s but the control alerted; Kepler-785 b: 1/12 fixed. | Fixed timing diagnostics do not validate blind refinements or weak-signal recovery. The [TOI-1338 benchmark](../planet_hunter/TOI1338_FROZEN_TIMING.md) remains a miss by 6.35 hours relative to that frozen model. |
| Eclipsing binary TIC 53847727 | The real three-sector quarter-alias replay matches [the archived output](../planet_hunter/quarter-alias-results.txt), SHA-256 `cdf340a858be368d323111821c1d201a592762a66656c01ef444eb47de29101b`. [The additional check](../planet_hunter/compare-quarter-alias-published.py) compares with [published Table 5](https://www.mdpi.com/2624-8174/8/4/81): four times the candidate alias period differs by 0.621 s from the published three-sector fit. The authors used a different method on the same observations; it is not an observationally independent holdout. The half-phase comparison is a geometric reference, not a measured secondary epoch. | One known binary does not establish classifier coverage, a false-alarm rate, or robust exclusion of all grazing binaries. No detector thresholds were loosened. |

The official archive card uses resources for all four app locales, including
its dynamically formatted provenance, status, and exact value. This does
not change the bootstrap mathematics, importer outputs, or deployment gates.
See [STScI TESS documentation and archive products](https://archive.stsci.edu/missions-and-data/tess)
and [the NASA data product description](https://heasarc.gsfc.nasa.gov/docs/tess/data_products.html).
