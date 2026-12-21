# SINTESYS: release limitation register

Baseline: `b8d3af0d49932f6b7f400da93ff2d7001af2da4d` on `integration-rc123`.
Source lines in the reviewed TSVs refer to that baseline. A removal records what
was formerly present there; run the inventory at the new commit to obtain updated
line locations and content digests. The follow-up started from `75dc5c0` and includes the
compile repair `c281d3e`: the APK, WASP-126, Roman OGLE and Hunter Android
API 30/35/36 failed before application tests at the same stale Hunter
`budget.spent` reference. This was not four independent scientific failures.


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
The generated `file-review-index.tsv` links individual files to reviewed
findings; `REVIEWED_FINDINGS_ONLY` is not a full-file pass.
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
| Autonomous Hunter | Derives the search window from verified coverage on both sides before running BLS, without fitting held-out flux. Keeps complete grid/pause receipts. Reports pending points vs blocked bands in all four languages. | File-backed Hunter no longer stops at 65,536: ordered global SDE and restart verified beyond that boundary. The 120M/420M limits are slices, not total completion rules. 0.6 d remains the active validation boundary. Real TOI‑6324 b was recovered near 0.27922562 d, but held-out sector supported only 4/64 and the off-event control 0/63. All-sector inventory is not complete FITS-acquisition coverage: the pinned list includes the special 1751 program. |
| Long periods and residuals | Removed the prior fixed eight-day BLS ceiling in earlier lots; eligible bounds depend on both actual spans. | Separate discovery/holdout event counts, cadence gaps, dilutions and transit overlap can reduce sensitivity. Masking deletes samples and cannot certify that no other planet exists. SDE and event counts are not calibrated FAP. |
| Catalogs / Terra | Removed client-side Exo.MAST and NASA exact-name truncations. Investigation routes paginate Gaia DR3, scoped USGS and SIMBAD with count/identity checks; exact TIC does not use a sample cap. | Official USGS completed 935 rows for the audited UTC window; Gaia official retry verified 1,346 DR3 sources in three pages after an earlier HTTP 503. SIMBAD live completion remains unconfirmed. Do not generalize exact-route evidence to all catalogs; Sentinel now follows verified same-scope OData continuation; Horizons keeps all rows of the explicit JPL query. EONET-specific consumers and legacy cross-checks have separate requirements. |
| Roman | Browses other positive program IDs and pages past a 20,000 offset, advancing by actual returned rows. Retains verified cache and separates commissioning products. | Public high-cadence commissioning images are not automatically calibrated light curves. Survey extraction, independent science validation, CGI planet discovery and Rogue classification remain unvalidated. Point Lens now uses all admitted samples rather than applying a 10,000-input cap; the larger synthetic validation is not a real Roman light curve. Persistent fitting restart and multimodel proof are still open. |
| Exports and persistence | Vetting CSV streams rows; PDF paginates all available Gaia neighbor evidence while keeping a compact preview. Diagnostic comparison-star IDs stay intact. | Staging verifies a complete nonempty export before opening the selected file, streams it and attempts cleanup on failure. No universal cross-document-provider atomicity is claimed; missing upstream evidence cannot be invented. |
| Ground transit planner | No TOP 80. Traverses the published qualifying subset by name keyset to exhaustion and exposes magnitude, period, depth, duration and twilight preferences. Removes caps on orbital epochs and returned visible events. | Keeps published common BJD‑TDB reference and observer geometry, not an arbitrary brightness/period cap. It is not a blind TESS survey. |

The observed MultiSector Harmonic Stitcher evaluates alias pages beyond k=200 without asserting uniqueness (real TOI‑663 replay). The asteroseismic age proxy no longer reports a clipped 13.8 Gyr as an estimate when outside its reportable range.

Primary references: [USNO twilight definitions](https://aa.usno.navy.mil/faq/RST_defs); [TESS data products and release notes](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html);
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
