# Combined exoplanet dashboard: all rows and bounded details

- Old Recharts sampling selected no more than 600 qualifying events from the mixed population. This lot replaces it on the production route with two exact, full-input density matrices (period vs source-qualified radius, period vs reported mass with source mass provenance). Invalid or unavailable values have separate buckets. The matrices count catalogue rows, not occurrence rates or individual confirmations.
- The existing Recharts numerical/detail views remain in **Browse individual chart points**. Their entire eligible input is addressable via indexed app-private disk pages (50 is a viewport size, not a population ceiling). The legacy radius/mass rules and row ordering/identity from the already deduplicated mixed repository are preserved. Recharts counts clearly cover the current page; the native overview counts cover all input.
- The chart producer appends UTF-8 records and 64-bit seek offsets using one pass, fsyncs both files before exposing the index, and discards failures/cancellations. Page access seeks without scanning preceding rows or copying the full population. This is a per-view private scratch index, not a crash-resumable catalogue or published reusable science snapshot. App-cache cleanup may remove it; reopening rebuilds it from a current source generation.
- **Open independently:** the original archive list route and PureTIC source still materialize in RAM; the dashboard now uses the bounded join described below, but rebuilds are not restartable. The standalone NASA disk graph is not altered scientifically.


## Repository join for the dashboard

The dashboard joins its inputs in a dedicated, disk-backed SQLite
transaction. It opens one pinned published NASA generation, streams candidate
rows and source-TOI IDs, then stages the curated fallback and the captured
PureTIC roster. Exact planet/event keys take priority in the existing order;
a different TOI on the same host is not a duplicate. The legacy rule that
suppresses anonymous PureTIC rows on hosts with named events is preserved.
The output cursor goes straight into the chart writer instead of building
another complete joined list. The chart and join reject corrupt or partial
input before exposing a result, and neither modifies the published cache.

The SQLite join, exact chart aggregate, and seek index are disposable.
PureTIC's pre-existing roster is still loaded as a list, the catalogue
browser outside this dashboard still uses the legacy mixed list, and
refresh may still allocate the independently retained NASA display view.
The separate official NASA source JSON remains sequential for direct queries.
No cross-source transactional catalogue snapshot or full restart of the
mixed chart/index after app exit is claimed.


## Durable, scope-bound chart publication

The mixed dashboard now attempts to restore its application-private complete index
before running the SQLite join. Scope identity binds the chart/join version,
the selected NASA generation and live/cached provenance, a streamed digest of
the exact NASA file, and the transformed bundled/Pure TIC publications captured
for the request. A persistent chart includes the count matrices, a checksummed
manifest, and SHA-256 integrity digests for record and seek files. Validation
scans both files with one fixed byte buffer before reuse; page access remains
indexed. A mismatch fails closed and triggers rebuild, without displaying a
previous scope as current. Process cancellation cannot expose an incomplete
generation; durable cache updates stage data/offsets/manifest before atomic
directory publication. The app keeps the latest and a previous generation where
possible, plus in-process active leases. Reopen validates file bytes, not a
claim that the source census is complete; cache is disposable and rebuildable.
Unchanged scopes skip the temporary SQLite join; a changed scope still needs
a fresh bounded join. The Pure TIC source flow and Archive list remain
materialized as before. No cross-process checkpoint of an incomplete build is
claimed.

## Archive combined listing on a separate all-row index

The Archive's regular list now uses the bounded, deduplicated mixed SQLite
publication rather than `getCandidatesFlow` and a second fully filtered list.
It has its own durable full-row cache; points without a usable orbital period,
mass or radius remain browsable. Same-source refreshes can reopen the verified
cache. Unfiltered reads seek directly; filtered queries currently scan all
records with the existing search/filter predicate, retaining at most 30
matching page rows. The filter count is over the complete merged population;
the row range describes only the visible page. Unmeasured rows do not become
zero-valued scientific inputs.

Remaining: the upstream Pure TIC repository still publishes an eager list;
the explicitly requested legacy snapshot path can still materialize its compatibility
snapshot; mixed filters are linear IO and first joins are not resumable.
These changes do not assert end-to-end bounds or test Android rendering.
