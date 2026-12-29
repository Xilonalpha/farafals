# Candidate finder: scoped classification and archive mapping audit

## Corrected

* The active Astrobiology sync now passes the existing PSCompPars projections, including mass provenance, radius attribution, TIC, and circumbinary flag, to the canonical archive mapping. Rows are keyed by planet name, not host TIC or hostname. Calculated radii are not presented as measured transit radii or used to assign an Earth similarity value. An RV minimum mass is not published as the true mass. The circumbinary flux model remains unsupported. A host without a TIC is not given a fabricated TIC. The sync still intentionally displays a selected fifteen-record flux/radius subset, not a catalog census.
* TESS triage uses the same canonical TOI component mapper as the archive. KOIs retain KOI/KIC identities; a pipeline-only disposition does not substitute for the archive verdict. A K2 EPIC host alone is insufficient to identify a specific signal. False alarms/positives are outside ranking; missing archive verdict is unknown. Fractional Kepler Robovetter disposition scores are not planet probabilities.
* Legacy K2 candidate transit depth is percent (×10,000 to ppm) and duration is days (×24 to hours). This does **not** retarget the K2 DTO to the successor TAP table. Invalid/nonfinite fields are not emitted as valid measurements. Kepler/TESS depths remain ppm; current PSCompPars depths are percent. The Kepler/optical magnitude used for internal ordering is not exposed as a TESS-band measurement.
* A radius-only mass forecast cannot be used as independent evidence of a mass-dependent population classification. Removed automatic rocky/EB, hot-Jupiter, super-puff, Neptunian-desert, "HZ terrestrial" and long-period transit anomaly assertions from this mapper. USP is a descriptive period range, usable without a radius, not an anomaly or composition finding. The explicitly bundled legacy PHL/CHEOPS comparison snapshots are not live inputs to this mapper; their original display labels are outside this change.
* The screening score is unchanged in intent: local noncalibrated ordering, not a FAP, SNR, confidence, discovery verdict or cross-catalog metric. There is no new validation or probability.

## Repeatable checks

NASA TAP sample (see `app/src/test/resources/candidate_finder/nasa-ps-sample.json`) used the same `PS_FIELDS` projection as the active Astrobiology code with `WHERE pl_name IN ('TOI-1338 b','TOI-1338 c','WASP-126 b','HIP 65426 b') ORDER BY pl_name`. SHA-256: `4cfd0d14f14a7e59c7712b55e9a68ecb0853c11a3a09d0679b2e49b2d4823627`. In this sample TOI-1338 b/c share TIC 260128333 but are independently keyed; both are marked circumbinary, and c's radius is labeled Calculated Value. WASP-126 b archive depth 0.70057248% converts to 7005.7248 ppm and is not the measured BLS depth from a different regression. The K2 conversion and invalid input checks are synthetic unit controls, not astronomical observations.

`./gradlew :app:testDebugUnitTest --tests com.synthesis.ExoplanetCandidateClassificationTest --tests com.synthesis.MultiCatalogExoplanetTest`. Standalone JVM execution can compile those tests with production DTOs, `ExoplanetCandidate`, `ExoplanetCandidateFinder`, `AstrophysicsConstants`, canonical `NasaArchiveCatalogIngest` and Gson/Inject/JUnit. This verification does not exercise Android rendering.

The NASA TAP server currently rejects `k2candidates` as unavailable. `TAP_SCHEMA` lists `k2pandc` with different identity/disposition columns; its (pl\_trandur) unit is `day` in the live schema while its HTML dictionary labels the column `hours`. The app has no production callers of the legacy `queryK2Table`; no automatic migration or real K2 search is claimed. Verify per-reference transit durations and the successor schema before introducing a new import.

## Sources

[NASA PS/PSCompPars definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_PSCompPars_columns.html);
[NASA TESS TOI definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_TOI_columns.html);
[NASA Kepler KOI definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_kepcandidate_columns.html);
[NASA legacy K2 Candidates definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_k2candidates_columns.html);
[NASA K2 successor TAP definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_k2pandc_columns.html);
[Thompson et al. 2018, §3.2](https://doi.org/10.3847/1538-4365/aab4f9);
[Rogers 2015 on size vs composition](https://doi.org/10.1088/0004-637X/801/1/41);
[Sanchis-Ojeda et al. on USP periods](https://arxiv.org/abs/1403.2379).
