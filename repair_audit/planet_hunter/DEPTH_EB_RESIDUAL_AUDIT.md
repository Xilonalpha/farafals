# Distinguish withheld coverage from negative results

The production candidate rules are unchanged. FITS amplitude, historical
catalogue depth, and planet reality are different observables; the catalogue
entries below establish a limitation, not the effects of altering Hunter.

- **Depth.** NASA Exoplanet Archive PSCompPars `pl_trandep` is percent.
  An official TAP query returned TOI-4860 b at 5.806% = 58,060 ppm
  (ExoFOP reference), and Kepler-1121 b at 0.00945% = 94.5 ppm
  (DR24 reference). Neither number predicts the depth Hunter would fit on
  TESS. The application marks an otherwise eligible peak outside 100–30,000
  ppm as **not vetted**; fitted value and limits appear in the evidence.
  It does not assert no transit. Widening needs real out-of-band FITS with
  eclipsing-binary, dilution, phase-control and held-out comparisons across bands.
- **Eclipsing-binary cohort.** NASA TAP gives TOI-1338 b, TIC 260128333,
  `cb_flag=1`; NASA's [discovery account](https://science.nasa.gov/svs/tess-satellite-discovered-its-first-world-orbiting-two-stars/)
  reports irregular transit timing around its eclipsing-binary host.
  TIC 260128333 is present in the exact [TESS-EBs S1–26 revision 1.0 CSV](https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv)
  used by Hunter; observed SHA-256 `97e81f6c01716a431379ab6bd37d1182b611a485107110e0eba830f817ba7a8f`.
  It may not occur in a chosen seed intersection: the actual run receipt keeps
  the intersection's withheld TIC IDs, policy, source and digest separately,
  not counted among analyzed targets. Rows are not negative classifications.
  Operational routing requires a validated circumbinary search that accounts
  for eclipse and nonperiodic transit geometry; merely dropping membership
  filtering is not such a validation.
- **Residual retention.** A/B retention of 65% each is an engineering gate,
  not a completeness or statistical criterion. An actual stop records the
  remaining and original counts separately, the failed criterion for each
  group, and the next pass as **not searched**. No altered mask, flux
  reconstruction or relaxed candidate threshold is used. Widening needs
  independent multi-planet fixtures with overlapping transit windows,
  matched controls and perturbation tests of the masking geometry.

To reproduce the catalogue examples using the [NASA TAP API](https://exoplanetarchive.ipac.caltech.edu/TAP/):

    SELECT pl_name,tic_id,pl_trandep,pl_trandep_reflink
    FROM pscomppars WHERE pl_name IN ('TOI-4860 b','Kepler-1121 b')

    SELECT pl_name,tic_id,cb_flag,pl_orbper
    FROM pscomppars WHERE pl_name='TOI-1338 b'

No calibrated probability is inferred. CSV uses a distinct run-scope row,
while JSON preserves the native run receipt. Historical candidate rows are not
assigned a later run's withheld IDs or fitted parameters.
