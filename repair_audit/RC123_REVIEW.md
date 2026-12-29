# SINTESYS | Candidate review record, 18 December 2026

Baseline 6434077cc5ca32f096d2c1a0c463407ee955830a. GitHub Actions run IDs below belong to this baseline only. Resolve runs at https://github.com/Xilonalpha/farafals/actions/runs/ followed by the ID.

* 50371475694, artifact 17261181302. JUnit XML contains 243 tests including RealExportRegressionTest.sectorThreeBundle. Zero skipped, failed or errored. Debug APK artifact 17260572600.
* 50371475712, artifacts 17259763366 and 17260961825. Five successful tests each on API 29 and 35 including RealBundleDeviceTest.sectorThreeBundle.
* 50371475844 passed the observational Kotlin workflow.
* 50371475779, artifact 17260253443. TOI-700, ICRS 97.0967865903209, −65.5793115481931 degrees, radius 60 arcsec. SIMBAD Harvard 5, VizieR Harvard Gaia DR3 25, VSX 1, ASAS-SN 0, Exoplanet.eu 4, ESO 50 retained with truncation. These are counts of returned records. Mirror freshness, proper motion, aliases, survey coverage and pointing geometry limit interpretation. No positive ASAS-SN match was exercised by this cone. The JSON preserves service URLs, requests, timestamps and selected fields, not complete server payloads.

## Candidate delta and reproduction

Reject partial HTTP responses and ambiguous required columns before positional screening. Unit fixtures exercise transport checks, duplicate coordinates, short rows, RA wrap, nonfinite coordinates and truncation. Fixtures supply no observational evidence. The detection statistic and thresholds are unchanged.

Use JDK 21, the committed Gradle wrapper and Android SDK matching app/build.gradle.kts. Run the steps in .github/workflows/android.yml, rc123-device.yml, international-catalog-probe.yml and wasp126.yml at the same SHA. Compare JUnit XML, device results and JSON with this record. Remote catalogs change. Debug signing keys and live data are not pinned. No guarantee of byte-identical APKs. Do not mix baseline counts with a subsequent run.

## Statistical interpretation

See [control diagnostics](residual_replay/fap_protocol.md) for segmentation, lag-one correlation and robust tails. Twenty distinct TICs without reviewed null labels cannot validate a noise-only reference distribution. Secondary searches, trial periods and harmonics are dependent. Treat each complete target search as one family of trials. Retain all trial maxima and validate the null model on held-out targets before computing a rank or survey adjustment. Both FAP fields remain unavailable. Pixel displacement and harmonic agreement require independent source identification.

References for reviewers include [Pont et al. on correlated noise](https://arxiv.org/abs/astro-ph/0608597), [NASA detection theory](https://ntrs.nasa.gov/citations/20250001893), [ESA Gaia](https://gea.esac.esa.int/archive/), [CDS VizieR](https://vizier.cds.unistra.fr/), [ESO TAP](https://archive.eso.org/cms/eso-data/programmatic-access.html), [IVOA TAP](https://www.ivoa.net/documents/TAP/) and [Exoplanet.eu](https://exoplanet.eu/catalog/).
