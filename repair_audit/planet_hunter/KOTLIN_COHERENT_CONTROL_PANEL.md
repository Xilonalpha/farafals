# Kotlin coherent shadow: six-target observational controls

This continues the exact Kotlin shadow solver on a new set of stars, not a new detector or gate. The experiment is a **selected, adversarial panel**, not an adjudicated independent null population. No estimates of FAP, completeness or specificity; no production caller, alerts or thresholds changed.

## Selection before replay

We locked eight TICs and broad bands/duration grids in `kotlin-coherent-control-pool.tsv` before reading their photometry. Choice was stratified by prior public classifications: two known-planet positives (bright and small), known eclipsing-binary or contaminated-field challenges, and two active-star subday-band challenges. Knowledge of the class informed the broad bands; neither the period nor epoch from the literature was an input to BLS or the shadow fit. This was a local freeze, not a public preregistration.

Query [MAST CAOM](https://mast.stsci.edu/api/v0/_services.html) `Mast.Caom.Filtered`, page 1, page size 500, column selector `target_name,obs_id,obs_collection,provenance_name,sequence_number,dataURL,t_exptime`, filters TESS, SPOC and the exact TIC. Require one unique 120 s pipeline `-s_lc.fits` product per sector, then choose the first three eligible sector IDs in ascending order. First two are the discovery set, third is held out. The replay separately checks chronological nonoverlap by actual sample times: a sector number alone is not temporal proof. Two requested controls, TIC 29914740 and TIC 452991693, returned complete zero-row responses for this query. They were recorded as metadata-only exclusions and not substituted with nearby apertures, FFI reducers or other instruments. This is not a claim that those sources were not observed.

The complete MAST JSON, independent metadata selection verifier, frozen SHA-pinned list and raw machine-readable score/status results accompany the report. 18 unique authentic FITS, six target-level triplets. The two preprocessing arms on each same star are not two independent experiments. The held-out sector is new to this SINTESYS replay, not necessarily unpublished or unseen by the published classifiers.

## Outcomes

Table uses RAW_PDCSAP discovery arm. Rows show supported/covered transits and the maximum built-in off-phase hit count from the **unchanged** validator. Prediction center, period and duration freeze before parsing the holdout. The exact existing solver comparisons include chronological checks, fixed off-phase controls and an ephemeris-only substitution before testing the full shadow shape. Exact arm-by-arm records of both preprocessing variants and signed depth controls are in `kotlin-coherent-control-results.tsv`.

| Object and discovery → held out | Seed check | Full shadow check | Interpretation |
|---|---|---|---|
| WASP-18 b, S2+S3→S29 | Repeated 21/21, control 0 | Repeated 21/21, control 0 | Bright known positive, unchanged. |
| TOI-561 b, S8+S35→S45 | Control alert 0/52, control 2 | Control alert 1/52, control 2 | Small known positive missed. Shadow period 0.4468355907 d versus catalog 0.446578 d; mismatch may accumulate and does not justify tuning against S45. |
| Pulsating EB TIC 309658221, S1+S2→S3 | Control alert 2/2, control 2 | Control alert 2/2, control 2 | Repeated eclipses are not planetary evidence; published binary period 7.5952 d. |
| Grazing EB TIC 53847727, S17+S57→S84 | Control alert 1/29, control 3 | Partial 15/28, control **0** | Crucial confound: coherent timing fits a subharmonic (~0.75276 d), about one quarter of the published 3.011048 d binary period. It improves recurrence and removes all existing shifted hits without making the signal planetary. Not promoted. |
| AU Mic, S1+S27→S95 | No seed in frozen subday band | No shadow attempted | Not a survey null; the known system hosts longer-period planets and is strongly active. |
| Proxima Cen, S11+S12→S38 | No seed in frozen subday band | No shadow attempted | Active-star challenge only. No observation-based certification of a null transit population. |

The decisive limitation is the grazing binary: 15/28 and zero off-phase hits are **not** scientific acceptance. A local alias score and control cleanliness do not establish planetary identity. The other binary is deep and easy for off-phase controls to reject. No fixture here establishes the general false-positive rate of the production pipeline, blinding of target selection, or reliable performance for shallow transit searches.

Primary sources used only to assign benchmark strata and interpret results: [NASA Exoplanet Archive WASP-18](https://exoplanetarchive.ipac.caltech.edu/overview/WASP-18); [TESS Project TOI-561](https://tess.mit.edu/tess-planet-count/); [TIC 309658221 binary study](https://doi.org/10.3847/1538-3881/ab1a3b); [grazing binary and blended nearby target analysis](https://doi.org/10.3390/physics8040081), confirming a 3.01104795-d orbit for TIC 53847727 and distinguishing TIC 29914740 from its neighboring aperture; [AU Mic and Proxima activity](https://doi.org/10.1093/mnras/stag1463); [NASA TESS blended-field bulletin](https://heasarc.gsfc.nasa.gov/docs/tess/tess-weekly-bulletin-sep-28th.html).

## Reproduce

From repository root, with a JDK and Kotlin 2.2.21:

```sh
dir=repair_audit/planet_hunter
python3 "$dir/check-kotlin-control-cohort.py"
python3 "$dir/replay-kotlin-coherent.py" /tmp/local-fits --self-test
python3 "$dir/replay-kotlin-coherent.py" /tmp/local-fits \
  --manifest "$dir/kotlin-coherent-control-products.tsv" --header > rerun.tsv
cmp rerun.tsv "$dir/kotlin-coherent-control-results.tsv"
```

The previous manifest remains the default. Added manual negative tests for incomplete triplet and invalid role order; both reject before any analysis. The replay uses the actual Kotlin shadow helper plus the existing Kotlin FITS parser, detrending, BLS and independent-sector validator. It does not exercise Android runtime, live Worker, visual audit, release CI or an unbiased null selection.
