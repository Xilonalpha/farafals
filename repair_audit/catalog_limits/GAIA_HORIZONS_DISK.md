# Investigation disk archives: Gaia and Horizons

Baseline: `d6c3cc24d950f09cf81d6bc9dbc85a1b33289fac`.

- Gaia: count, ordered keyset traversal (exact, increasing 64-bit source IDs, 500 per requested TAP page), and count recheck use the selected DR3/DR4 release and exact 0.25° ICRS cone. Successful coverage means these checks passed, not an upstream transactional snapshot. Each validated source is written to app-private JSONL without a whole-cone list or ID set. JSONL includes both original TAP values and an exact string copy of source_id.
- Horizons: Retrofit consumes JPL's official `format=text&CSV_FORMAT=YES` body as a stream rather than parsing a very large JSON string. The parser verifies the ephemeris markers/epoch format and writes each CSV row immediately. It retains source header and trailer separately, including original units/reference-frame metadata when supplied; it does not invent UTC conversions or state-vector quantities absent from the source. It can fail on the provider's own interval/request limits, unexpected formats, malformed records, interruption or disk capacity; the former local 20,000-row cap is not used by this route.
- The archive seals with row count and SHA-256 over preceding JSONL lines; fsync and atomic promotion prevent incomplete files from being advertised as complete. Export opens only a completed archive scoped to the current investigation, checks seal/data on the same descriptor, and streams it to a user-selected document. Interrupted upstream transfers restart their request; no in-progress server/disk resume is claimed. Android storage provider write errors are reported.
- Investigation's existing in-memory analysis/Room importer receives the complete cohort when within its previous 20,000-row resource bound and a defensive 32 MiB estimate for retained row objects. Beyond either bound, the archive/export still preserves all rows, but no arbitrary subset enters scientific inference. Logs separately state archived and included counts; the screen can export every archived row. No claim that downstream inference processes all archived rows. Legacy compatibility List APIs still reject >20,000 rather than silently truncate, but are no longer the production investigation routes for Gaia and Horizons. Streaming analytic algorithms and chunked/resumable upstream retrieval remain follow-up work.
- Tests: artificial data fixtures exceed 20,000 for both processing paths, failure controls reject interrupted/tampered archive, and old official Mars response tests still pass. The live replay harness takes `gaia` or `horizons <official-format=text-file>`; run it with Gson, kotlinx-coroutines and the production parser/writer Kotlin files. Android/emulator, full app CI, and Storage Access Framework were not exercised in the standalone JVM replay.

Primary API documentation: [ESA Gaia TAP](https://gea.esac.esa.int/archive/documentation/GDR4/Gaia_archive/chap_archive/sec_cu9arch_intro/ssec_cu9arch_TAP.html), [JPL Horizons API](https://ssd-api.jpl.nasa.gov/doc/horizons.html).

Live exact production parser/writer verification: Gaia DR3 (RA 12°, Dec 89.9°)
1,346 validated sources; official JPL Mars OBSERVER daily 2024-01-01–15, 15
validated rows. A separate official JPL VECTORS replay used body 499, Earth
center 500@399, VEC_TABLE=1, the same endpoint dates and a one-minute step:
20,161 verified rows (including both endpoints), 2,484,210 response bytes,
source SHA-256 `bcb2001900878a976f9907bd9083e2603cf4d37fc3c1ccd80ccfc4f450c112d2`.
The actual production writer and verifier accepted all 20,161 rows; example
sealed JSONL payload SHA-256 `caa27cd43147b7549ed48cb9761960b12422db5e2bb6d7fae9ee68040d077035`.
Standalone Kotlin tests: 11/11; live queries are archived evidence, not proof
of UI or Snapdragon/Android memory measurements.
