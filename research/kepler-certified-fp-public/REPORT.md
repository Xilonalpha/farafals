# Qualification of the public MAST Kepler false-positive catalogue

NASA Exoplanet Archive [FPWG table definition](https://exoplanetarchive.ipac.caltech.edu/docs/API_fpwg_columns.html), [DOI 10.26133/NEA18](https://doi.org/10.26133/NEA18), distinguishes certified astrophysical false positives, false alarms, inconclusive/pending and possible planets. It is an event-selected table, not a population of stars certified free of transits. The historical MAST [catalogue directory](https://archive.stsci.edu/kepler/catalogs.html) advertises a June 2016 CSV related to DR24.

Four bounded public metadata requests, no protected identifiers: NASA legacy API returned HTTP 200 but application ERROR (invalid table fpwg); TAP schema returned 46 tables, no FPWG; MAST direct advertised CSV returned HTTP 200, 35,621 compressed bytes and valid gzip; MAST alternative `kepler_fp.tar.gz` returned HTTP 503 after 33.19 s. Do not retry equivalent requests. Raw bytes saved locally (pins in PLAN.json). The MAST CSV actually contains pipe-delimited 21 columns, 599 events, 592 KICs, every update dated 2012-08-06, no explicit FPWG high-level disposition column. It therefore cannot be assumed to be the later certified release despite the advertised filename. Legacy free-text comments (e.g. APO, binary, spurious detection) are retained but are not automatically adjudicated as current truth.

Independent whole-public-table join against existing 34,032 official DR25 TCE rows and the published 196,762-row KIC/Gaia DR3/TIC identity catalogue:

| Relation at original descriptive 1% orbital-period tolerance | Events |
|---|---:|
| Exactly one directly matching DR25 period | 358 |
| Multiple directly matching DR25 periods | 170 |
| Only half/double-period match | 38 |
| KIC has DR25 TCE but no matching period | 17 |
| KIC has no DR25 TCE | 16 |

576/592 hosts have at least one DR25 TCE. 583 have public DR3 matches, 582 unique DR3 and TIC aliases, 17 have a non-single-star flag. These are nominal metadata associations only, not aperture, astrometric covariance, or orbital source verification; no epoch comparison across unsupported time conventions. Python and independent SQLite period join agree, and both full result executions identical. These old false-positive events may inform an eventual Kepler-specific vetting challenge, but none is certified as a Hunter independent null, nor can a Kepler event disposition directly calibrate TESS FAP/FPP/NFPP. A newer authenticated FPWG table is still needed for high-reliability challenge labels. The DIAmante/DTARPS published 7,377-row selected analysis list is likewise not an independent null denominator despite the 976,814-light-curve searched population ([Paper I](https://doi.org/10.3847/1538-3881/ad29f0)).

No new protected identities, matching or photometry; no production modification. Only aggregate verification code/report added, no individual catalogue rows published. RESULT SHA 8f04a18df6eba48e6619e4d38d3715e5b42e95d34a4ed4ec9519e0441c21cbe2.
