# NASA Exoplanet Archive population: page streaming and remaining memory admission

Audited baseline: 6ef314d5d60b1eb94c907cce3e8565ca28fb0fb6.

* `NasaArchiveCatalogIngest.kt:35` and `NasaArchiveDiskSnapshot.kt:19`: 100,000
  eligible source rows per table is a mobile in-memory admission limit, **not**
  a NASA TAP limit or a count of rows silently discarded. Larger populations
  fail before downloading table pages and report the table and actual count.
* `ExoplanetCatalogRepository.kt:370–385`: all three raw DTO populations used to
  coexist with the mapped rows. The new path maps each verified page directly
  into its private destination; only DTO pages are transient. Strict keyset
  ordering already proves uniqueness, so it avoids a second full cursor set.
  A partial fetch never publishes a population. Completed-table count checks,
  identity, mapping/merge criteria and full eligible consideration are unchanged.
* `NasaArchiveDiskSnapshot.kt:32–56`: the existing 100 MiB snapshot size guard
  now cuts off the UTF-8 output **before** the temporary file can exceed the
  guard, not after serialization. The previous good snapshot survives
  validation, budget or I/O failure; the incomplete private file is deleted.
* Final merged lists, catalogue UI, on-read Gson deserialization and cache
  fallback still materialize the full accepted population. A durable staging
  database, indexed cross-table matching, and paging in the UI and offline
  restore must all land together before allowing >100,000 rows. File streaming
  alone does not make an unbounded in-memory result safe. No existing stored
  rows are removed by this change.

Source protocol: [NASA Exoplanet Archive TAP guide](https://exoplanetarchive.ipac.caltech.edu/docs/TAP/usingTAP.html).
The service page size is independent of total eligible rows. A matching count
alone cannot prove transaction isolation against same-size concurrent NASA
mutations; the client does not claim that guarantee.

## Disk-first ingestion (d6c3cc2 follow-up)

The fixed 100,000 row admission was removed. The client now writes projected
verified rows and all official TOI identifiers to app-private staging files,
one TAP page at a time; it does not allocate a mapped population until the
three count/ordering checks have passed. A completed merged snapshot still uses
the existing atomic fsync/replace path and compatible JSON format. A cancelled
or failed fetch never replaces it. Incomplete spools are not treated as
observations or resumed across runs, because TAP does not expose a transaction
snapshot token proving the catalogue remained unchanged between sessions.

Byte/resource protections remain: private staging and published JSON have a
100 MiB byte budget, and the full-list UI has a heap-based materialization guard
for both initial merge and offline restore, rather than a fixed row count.
This guards the current eager UI but does not make it an unbounded page reader.
When the heap guard stops publication, the previous good file remains. The
staging allocation and snapshot are local only, not Google Play publications.

## Indexed cross-table merge and bounded snapshot reads (d298da4 follow-up)

Before atomic publication the production merge no longer loads three
simultaneous mapped lists. Its private SQLite index stores candidates keyed by
archive identity, with separate TIC and canonical-name keys. The merge visits
the rows in the old order, applies the same relative-period test in Kotlin, only
accepts the same unique aliases, and records which TOIs/KOIs were consumed in the
index. False-positive suppression by official TOI ID and the circumbinary rule
remain. The JSON snapshot is serialized incrementally; failure leaves the
published snapshot intact. This is a private temporary SQLite index, not a Room
schema change. The disk safety check reserves room for SQLite indexes/journaling.

`readPage` reads at most its requested rows from a generation-stamped
published JSON file even when eager cache restoration is disabled. Cursor offsets
are per generation; stale generation and out-of-range cursors are not treated as
successful pages. This foundation is not yet a whole-application UI migration:
the existing list/dashboard and offline/live overlay presentation still use an
eager compatibility result and retain its heap-based admission. The JSON page
reader scans to the requested offset; it is bounded in memory, not random access.
A direct indexed consumer with exact global chart sampling/counts and shared
filter/provenance semantics remains open. Incomplete upstream stages are not
reused across sessions without an upstream snapshot token.

When the complete serialized, verified import cannot be safely presented by
the legacy eager list, it is retained as a separate `.diskverified` generation.
The last good display snapshot is never replaced by that generation. The
current refresh reports disk-only raw counts and the earlier display state;
`readPage` can read either verified generation by its retrieval timestamp.
Older builds can still read the existing published cache unchanged.


### Archive disk browser

The Archive has a separate, local **Browse NASA snapshot** view for the newest
published official NASA generation, including the separately retained
disk-verified copy. Its source timestamp is UTC (not refreshed on read), and
the existing search and science filters operate on the complete NASA generation
before counting and paging. The result count is the number of matches among
merged NASA rows, not a sum of TAP source counts or a count of the displayed
page. Only 30 cards are retained at once; this is a UI window, not a data cap.
A truncated/corrupt snapshot is not reported as an empty match. Switching views
does not overwrite the previous combined snapshot. This browser intentionally
excludes other catalogs; the combined view and population graphs still have
their legacy in-memory source and are not represented as full NASA-disk charts.

Remaining: each filtered page scans the JSON generation linearly (bounded heap,
not indexed seek). No claim of Android/emulator validation or device throughput.
The JVM regression uses synthetic inputs solely to check scope, counts, order,
paging, corruption and previous-generation retention.

The cached-NASA view releases the combined-list view-model subscription
when selected. In the same single-pass page scan, five orbital-period bins
and an unavailable-period count summarize **all matching cached rows**.
Bins describe counts by period in days, not a population density or
selection-corrected occurrence rate. The chart does not retain every row,
and is not a replacement for the existing combined-catalogue dashboards.


### Disk-backed population dashboard

When a cached NASA generation is available, Dashboard defaults to a separate
native NASA population graph. It evaluates all merged rows from one pinned
generation without transferring raw points into the WebView, or subscribing
to the combined catalogue flow. A bounded sequential scan retains one row
for the existing browse API, five period bins, five Earth-radius bins, missing
counts and confirmed/unvetted counts using the same classification as Archive.
Invalid or missing values have explicit counters, and buckets plus missing
sum to the matching rows. No per-planet inference, no claim of sample
representativity, and no implication that all reported radii are measured.
The prior combined WebView remains selectable with its own existing scope.
