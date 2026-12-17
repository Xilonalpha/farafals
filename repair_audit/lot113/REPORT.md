# Lot 113 — FITS quality gate

Block observational transit search if the parsed quality status is not FILTERED_QUALITY_ZERO. Preserve the existing conservative zero-only filter; this may discard usable corrected cadences. No changes to UI or other algorithms.

References consulted 2026-12-17:
- https://outerspace.stsci.edu/spaces/TESS/pages/14563420/2.0%2B-%2BData%2BProduct%2BOverview
- https://heasarc.gsfc.nasa.gov/docs/tess/data_products.html
- https://docs.astropy.org/en/latest/timeseries/bls.html
- https://doi.org/10.3847/1538-4365/abefe1

Static checks only; no Kotlin build, no new FITS observations, no live service certification. Gaia DR4, TLS and statistical validation not implemented in this lot.
