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
