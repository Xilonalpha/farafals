# Independent native-rate review checkpoint
Source ref: a32a2a62ff29738a8363203fb437312984298d59 (application code 7a791f1).
Six fixed TICs and twelve original archival FITS, sector pairs as in manifests.
Kotlin 2.2.21 with JDK 21. Run reproduce.sh REPO OUTPUT KOTLINC. This invokes the
existing standalone ShadowRegionReplay and production Kotlin numerical source
slices, not Android or the WorkManager/export runtime.

The same three period arms ran without period/epoch input: standard dominant,
short-band review, ultra-short review. A determines the timing fit; B photometry
is used only for the fixed-period/epoch prediction. B span is used for search
planning. Selected host categories and exact archival files precede scoring.
The first manifest preserves Kepler-444's original timeout state; the second
reruns only the same predetermined FITS after those transfers finished.
No substituted targets, production-gate changes, or FAP calibration.

- TOI-431 b and TOI-500 b: published periods about 0.490047/0.548177 days;
  short arm 0.490028702/0.548114802; B 25/42 (one control) and 2/42. Neither passes.
- K2-141 b: published period ~0.2803244 days; ultra arm 0.280332343; B 0/69,
  one control. Long S42→70 gap limits the fixed-fit prediction; the experiment
  does not isolate a causal mechanism or test published-epoch recovery.
- EB TIC 20072363: short arm 0.516390738; B 40/40, zero controls, passes temporal
  repeat alone. EB TIC 29706981: 49/49 but one control, fails. Catalogued EB
  controls are not an independent pure-noise population or a FAP denominator.
- Kepler-444 b/c: published Kepler-band depths ~27.5/44.0 ppm, periods
  ~3.60011/4.54588 days; dominant TESS arm found neither (5.651423109 days,
  B 0/5). This is only a dominant-search result; it says nothing about an
  optimal detector, expected depth in the TESS band, or the star's other planets.

Sources: NASA Exoplanet Archive overview entries for TOI-431, TOI-500, K2-141,
Kepler-444; CDS SIMBAD Kepler-444 TIC 394172596; fixed STScI sector script
and MAST archive identities in manifests; TESS Eclipsing Binary Catalog
https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv.
