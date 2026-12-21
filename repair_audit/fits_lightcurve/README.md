# FITS light-curve audit on 38ec1c7

Scope: production Kotlin LC BINTABLE parsing and the beginning of loading an
independent light curve. This is separate from TCE DVT ingestion, pixel/tpf
analysis, catalog detection, BLS validation, calibrated FAP, and Android CI.

## What was corrected

- Reject DV event/Statistics products at the independent LC entry point. The
  real MAST S46 DVT contains PDCSAP_FLUX and QUALITY in Statistics, so column
  names alone do not prove an original LC product. Legacy DVT isn't silently
  used as unconditioned independent input.
- Check HDU timing and the selected scalar column's overrides (TCTYPn and
  TRPOSn; supported subset only). A global TIMESYS=TDB does not establish a
  BTJD coordinate if TIME is explicitly overridden to UTC or a non-barycentric
  reference. Unsupported table-coordinate transforms and alternative
  reference-epoch conventions are refused, not guessed. The original TIME is
  converted to BTJD/TDB with the declared epoch and unit; TIME is never
  reconstructed from PHASE or the product's geometric sector. TIMEDEL is
  nominal sample spacing, not the actual gap-free spacing.
- Check conflicting target/sector metadata and explicitly non-TESS telescope
  declarations. If available, retain accepted CADENCENO beside time/flux/error,
  and reject duplicated IDs instead of counting independent measurements.
  QUALITY stays exactly zero when present; its 64-bit bits are not downcast.
  The parser still reports missing QUALITY distinctly (not zero); the
  independent production LC loader refuses unverified quality. Missing
  target/sector metadata cannot pass a caller's strict identity expectation.
- Preserve the original linear flux and only expose a matching documented
  uncertainty. Recognize normalized MIT/QLP fields by the documented
  MIT/QLP LIGHTCURVE schema; do not infer units from magnitude. Explicit
  magnitude values are not accepted as linear flux; explicit mismatched
  uncertainty is excluded from weights but does not silently remove
  scientifically usable flux rows. An invalid uncertainty is not filled.
- MIT QLP renamed KSPSAP_FLUX to DET_FLUX with S94. The actual S94 product has
  both the raw SAP and detrended DET columns, so legacy code chose raw SAP.
  The parser selects the declared detrended DET column in this MIT schema,
  retains SAP distinctly where that is the only supported source, and never
  swaps error columns. The real S94 fixture has no finite positive formal
  uncertainties in the selected rows, which remains explicitly unweighted.
  Legacy QLP BJDREFR is interpreted only within its documented product
  family and conflicting reference fractions are rejected.
- The row reader and initial staging cooperate with cancellation. This is not
  a claim that every blocking HTTP call or the Hunter worker is covered by these
  tests.

## Primary references

1. [TESS Science Data Products Description, SPOC LC columns and units](https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/active-missions/tess/_documents/EXP-TESS-ARC-ICD-TM-0014-Rev-F.pdf#page=37).
2. [MAST DVT notebook, separate TCE and Statistics HDUs](https://spacetelescope.github.io/mast_notebooks/notebooks/TESS/beginner_how_to_use_dvt/beginner_how_to_use_dvt.html).
3. [FITS time WCS standard](https://fits.gsfc.nasa.gov/standard40/fits_standard40aa.pdf#page=42)
   and [MAST scalar time-column overrides](https://outerspace.stsci.edu/spaces/MASTCONTRIB/pages/428050755/Tips%2Bfor%2BTime%2BDomain%2BMissions).
4. [MIT/MAST QLP product specification, table 1 for relative flux and error](https://archive.stsci.edu/hlsps/qlp/hlsp_qlp_tess_ffi_all_tess_v1_data-prod-desc.pdf#page=4);
   [MIT QLP S94 schema change](https://tess.mit.edu/qlp/)
   and [MAST QLP timing notices](https://archive.stsci.edu/hlsp/qlp).

## Reproduce

From repository root, use Java 17+, `curl`, Python 3 and Kotlin JVM 2.x.
Set `SINTESYS_FITS_CLASSPATH` to jars for Gson, OkHttp, Okio, Retrofit,
javax.inject, coroutines, JUnit and Hamcrest; run
`bash repair_audit/fits_lightcurve/run-host-replay.sh /absolute/path/to/scratch`.
The harness compiles the full production parser and typed science helpers;
the pure `vettingTic` function is copied byte-for-byte from its production
Android-adjacent compilation unit. All genuine downloads are pinned in Kotlin
by SHA-256. No large input FITS is committed. Host / Android evidence is kept
distinct; mutation controls are not scientific observations.

| Product | Native spacing | Selected linear flux | Valid / raw | Errors |
| --- | ---: | --- | ---: | --- |
| SPOC TIC 261136679, S27 | 20 s | PDCSAP (e−/s) | 96,294 / 105,285 | complete |
| SPOC TIC 110996418, S46 | 120 s | PDCSAP (e−/s) | 15,617 / 19,542 | complete |
| MIT QLP TIC 110996418, S46 | 600 s | KSPSAP (normalized) | 3,065 / 3,707 | complete |
| MIT QLP TIC 2211313, S94 | 200 s | DET (normalized) | 4,679 / 5,298 | no valid formal error |
| SPOC DVT TIC 110996418, S46 | N/A | not an independent LC product | rejected | N/A |

This does not validate all instrument providers, all QLP reprocessing versions,
or a BLS detection. MAST documents QLP timing corrections in s74–79 (v02) and
s99–104 (redelivery status dependent); do not infer correctness for those other
products from these controls. Across arbitrary LC representations, this parser
does not implement every FITS time WCS transform. The independent parse result
contains physical cadences, but exactly which remain for a transit search also
depends on caller gating, detrending, duplicate timestamp handling, and search
policy. The 120-second threshold/50,000-row cap in Hunter is distinct from
successful parsing of a 96,294-cadence 20-second observation. No scientific
threshold, normalization/detrending function, or FAP was changed here.
