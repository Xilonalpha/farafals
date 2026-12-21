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
