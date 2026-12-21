# Ten limits: decision record

Baseline: `6ef314d5d60b1eb94c907cce3e8565ca28fb0fb6`. This register distinguishes
scope controls, data quality and materialization ceilings.

| Item | Interpretation |
|---|---|
| Hunter 100–30,000 ppm | PRESERVED as an engineering range, not a physical planet bound. Hunter now distinguishes a peak outside the gate from a vetted negative. Official catalogue examples lie on both sides; no direct BLS equivalence or calibrated FAP follows. |
| Hunter eclipsing binaries | PRESERVED. Records withheld TICs, the EB catalogue and its digest separately from analysed targets. TOI‑1338 is a real circumbinary example; the roster exclusion is not proof of no planet. |
| Hunter 65% | PRESERVED. Measured A/B original and remaining counts and rejection reason are retained where a residual pass cannot execute. This fraction is not a detection probability. |
| Gaia Investigation 20,000 | Materialized cone limit; count/coverage is checked and the result fails closed above the guard. Prior verified results cannot be presented as a fresh complete cone. |
| NASA catalog 100,000 | KEEP fail-closed for current merged List/restore. Maps verified pages directly rather than retaining three raw DTO populations. Byte-bounded snapshot write preserves the last good cache on failure. |
| TESS Archive Survey 200 | PARTIAL: 200 is a page, with persistent numeric+text key and counted coverage. In the exact live scope the provider returned 838/918 before an empty page (including with the tie-break); the pass now fails explicitly instead of saying complete. The raw FITS Hunter is separate. |
| Pure TIC 150–200 | NASA PC/APC/KP routes now have 150-row keyset pages without stopping at the first page or dropping rows after mapping. Three live pages yielded 450 ordered unique keys. VizieR PHT remains a 200-row preview after timeout/503; no claim of full traversal. |
| International catalog 50 | Removed the local truncation. Preserve every available in-cone row in the verified response and report actual counts. Remote 51-row preview parameters remain explicit where no stable full-query pagination is validated. The actual Exoplanet.eu CSV contained 8,771 rows; production Kotlin retained all seven in-cone TRAPPIST‑1 records in the test. The >50 case is a synthetic parser regression. |
| EONET Investigation 15 | REMOVED for the Investigation consumer. Explicit 30-date UTC open-event window on NASA EONET; 35 unique official events replayed through the parser. Not all EONET history. |
| Horizons 20,000 | Safety guard before materialization, not a limit on the trajectory. The current short investigation window requests only 15 rows; a large arbitrary date span needs time-segmented or streamed capture with explicit endpoint conventions. |

Sources: [JPL Horizons API](https://ssd-api.jpl.nasa.gov/doc/horizons.html),
[STScI TESS sector files](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html),
[ESA Gaia TAP](https://gea.esac.esa.int/archive/documentation/GDR4/Gaia_archive/chap_archive/sec_cu9arch_intro/ssec_cu9arch_TAP.html),
[NASA Exoplanet Archive](https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html),
[NASA EONET API v3](https://eonet.gsfc.nasa.gov/docs/v3).

The earlier engineering replay failed on the official S97 index with curl exit 52 (empty reply). Bounded retries now include that class of error, stay HTTPS-only, and still fail without the official product. The exact live S97 index was redownloaded (2,561,010 bytes; SHA-256 `5302154092858f40f99833f3c2af5d161e956649787fc24db3007b87e1dd7344`). This does not certify emulator TLS or full Hunter CI.

CI follow-up: the `6ef314d` APK failed compiling the legacy Horizons override because it omitted the new `CSV_FORMAT` argument. The fixture now implements the exact API signature and tests OBSERVER calendar rows and VECTORS Julian-day CSV rows without relabeling time as UTC. This is a compilation/test-receipt repair, not another JPL science result.

## Cumulative follow-up after d6c3cc2

The table above is the historical evidence at d6c3cc2, not the current
behavior. See [the updated audit and evidence register](DEC21_FOLLOWUP.md).
