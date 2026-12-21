# SINTESYS: release limitation register

Baseline: `b8d3af0d49932f6b7f400da93ff2d7001af2da4d` on `integration-rc123`.
Source lines in the reviewed TSVs refer to that baseline. A removal records what
was formerly present there; run the inventory at the new commit to obtain updated
line locations and content digests.

## Reproduction and scope

```bash
python3 -m unittest discover -s repair_audit/limitations -p 'test_*.py'
python3 repair_audit/limitations/inventory.py --out app/build/reports/limitations
```

The generated `inventory.json` contains a SHA-256 and line count for **every**
production Kotlin source under `app/src/main`, including files with zero hits.
`source-candidates.tsv` lists numeric/control-flow/pagination/timeout candidates
with exact locations. This is a deliberately broad **source** inventory: it has
false positives and cannot establish exhaustive behavioral or protocol review.
An item tagged `MACHINE_CANDIDATE_NOT_REVIEWED` is neither safe nor defective
until a reviewer follows its call path and, where required, executes it.

The reviewed registers distinguish evidence and decision:
- [Hunter and TESS](../planet_hunter/HUNTER_LIMIT_REGISTER.tsv)
- [Catalogs, Gaia and Terra](../catalog_limits/limits.tsv)
- [Roman](../roman/LIMITATIONS.tsv)
- [Export and storage](../final_release/EXPORT_STORAGE_LIMITS.tsv)
- [Other scientific modules](science.tsv)
- [Android/transport](operations.tsv)

Keep a threshold only under a stated purpose: observational coverage, finite
statistical evidence, security/integrity, platform resource protection, or an
explicit product/source scope. A client preview is not an acquisition cap; a
page size is not a full result limit; an interrupted scan is not a negative.

## Changes and remaining limits

| Surface | Corrected | Still limited |
|---|---|---|
| Autonomous Hunter | Derives the search window from verified coverage on both sides before running BLS, without fitting held-out flux. Keeps complete grid/pause receipts. Reports pending points vs blocked bands in all four languages. | 0.6 d remains the boundary of the active validated mode, not a physical minimum. Large grids above 65,536 remain explicitly blocked. Durable 120M/420M work slices do not advance target cursor on incomplete grids. Currently selectable rosters and the packaged SPOC snapshot (S1–100) are not all TESS observations. |
| Long periods and residuals | Removed the prior fixed eight-day BLS ceiling in earlier lots; eligible bounds depend on both actual spans. | Separate discovery/holdout event counts, cadence gaps, dilutions and transit overlap can reduce sensitivity. Masking deletes samples and cannot certify that no other planet exists. SDE and event counts are not calibrated FAP. |
| Catalogs / Terra | Removed client-side 5-item Exo.MAST investigation truncation and the arbitrary TOP 10 in NASA exact-name matching. | Evidence for exact routes must not be generalized to all API operations. Some legacy and cross-catalog endpoints still use search previews or unverified paging; see reviewed rows. |
| Roman | Browses other positive program IDs and pages past a 20,000 offset, advancing by actual returned rows. Retains verified cache and separates commissioning products. | Public high-cadence commissioning images are not automatically calibrated light curves. Survey extraction, independent science validation, CGI planet discovery and Rogue classification remain unvalidated. |
| Exports and persistence | Vetting CSV streams rows; PDF paginates all available Gaia neighbor evidence while keeping a compact preview. Diagnostic comparison-star IDs stay intact. | Export completeness applies to evidence actually acquired and accepted, not arbitrary absent server observations. Storage safety and Android export permission remain. |
| Ground transit planner | Removes two silent caps on orbital epochs and returned visible events. | Keeps the selected bright/ground-observable NASA subset and observer geometry. It is not a blind TESS survey. |

Primary references: [TESS data products and release notes](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html);
[STScI sector product lists](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html);
[Kovács, Zucker & Mazeh BLS](https://doi.org/10.1051/0004-6361:20020802);
[NASA Archive planetary systems columns](https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html);
[STScI Roman high-cadence commissioning datasets](https://roman-docs.stsci.edu/roman-news-hub/roman-commissioning-datasets/high-cadence-time-series-datasets);
[Android foreground restrictions](https://developer.android.com/develop/background-work/services/fgs/changes);
[RFC 9110 Range and validators](https://www.rfc-editor.org/rfc/rfc9110.html#section-14).

Release gates: run the visual matrix plus focused tests, the full API 30–36
Android instrumentation and residual suite, live FITS where declared, and the
scientific benchmark workflows on the exact candidate. Static inspection,
separate builds, or fixtures do not certify publication or physical-device
behavior. Do not mark the semantic audit exhaustive or publish automatically.
