# Pure TIC: transaction-pinned Room roster reader

- Existing `PureTicDao.observeAll()` and `PureTicCatalogRepository.dynamicCatalogFlow` remain in use by legacy XILON and ingest consumers. Their eager allocations are **open**. This patch supplies a bounded alternative; it does not switch those production consumers or claim app-wide limits are gone.
- New ascending physical SQLite rowid keyset reads a maximum 128 live entries at a time (configurable for tests) within one Room transaction. Obsolete DB seeds are excluded; bundled seeds come from this build. No `OFFSET`, no schema upgrade or new persistent index: SQLite rowid range already supplies the page, and the scratch roster uses a matching sort index.
- A temporary disk-backed SQLite roster preserves logical provider/fallback identity, highest ingestion timestamp, deterministic physical first on ties, exact suppression of a bundled seed by live key or matching TIC/name, and stable full output ordering. All seen live TIC/name pairs are recorded even if that physical row lost a logical-key comparison. Distinct TOIs sharing one TIC are not collapsed by host identity.
- Rows are streamed from the finished scratch roster; failed/canceled reads delete the scratch and expose no partial population. Integrating a consumer will still need to account for Room transaction occupancy (writes queue during the source spool; duration must be profiled) and available storage. Snapshot construction does not persist restart checkpoints.
- References: [Android SQLite performance best practices](https://developer.android.com/topic/performance/sqlite-performance-best-practices) and [RoomDatabase.withTransaction](https://developer.android.com/reference/kotlin/androidx/room/RoomDatabase#withTransaction(kotlin.coroutines.SuspendFunction0)).

## Production activation: mixed Archive and Dashboard

Both mixed routes now use one transaction-pinned Room roster snapshot. Two
close-scoped reads of the same immutable scratch roster supply (1) the exact
transformed fingerprint and (2) the mixed join, only on a cache miss. This
prevents an insertion, rename, update or deletion between source fingerprint
and chart/archive preparation from being assigned the wrong cache scope. Pure
TIC table invalidations wake the routes without querying and retaining a list.
The official NASA cached/live bit and official byte fingerprint remain in the
scope; old index versions automatically miss the updated scope. Dirty/canceled
builds expose no partial catalogue.

The legacy XILON list API is preserved, including bundled seeds until the
observer emits. Its eager observer now starts only when a legacy list or
candidate consumer uses it; ingestion that still needs legacy dedup awaits
the initial snapshot. Automatic MAST polling uses a Room existence probe for
its explicitly shaped TOI provider key and exact bundled key fallback; this
does not materialize the full Pure TIC list. XILON consumers that intentionally
request the legacy list still materialize it. Filtering the combined Archive
still scans its on-disk list, and an unchanged scope must still stage and hash
the local source before reopen. Room writes queue during the transaction-bound
Pure TIC spool; no full-app memory/throughput or client UI claim is made from
the source migration alone.


The first combined regression exposed a pre-existing acquisition-time bug:
the generic candidate constructor assigned the current instant when mapping
a Pure TIC row. Identical contents therefore had different digests, and an
unchanged index would be rebuilt. The transformation now carries each
persisted live ingestion time forward; bundled candidates use the unknown
sentinel, never a new acquisition. The integration test checks the explicit
timestamp, reuse after recreating the catalog repository, and invalidation
after a real Room write. A receipt without an original recorded timestamp
does not become live merely because the UI has been reopened.

## XILON migration after e555bfc

The subscribed browser pins one deduplicated disk roster per Room revision.
A filter change rebuilds a disk order index of matching keys. The timestamp
tie breaker is the original roster ordinal. A navigation request only reads
the selected 15 payloads. The size of one page never restricts the match
count. Room invalidation cancels the scoped reader, releasing temporary
files. The persistent source remains Room. Cancelled or failed indexing is
not an empty result. Retry opens a new snapshot. The filter keeps valid
negative stellar magnitudes and places missing measurements last.

Live TOI and CTOI ingestion checks provider keys against Room and seeds
without collecting observeAll or waiting for the first emission. Target
lookups use the TIC prefix of the Room primary key, then reconcile live
rows and bundled entries for that TIC. Multiple periods can coexist.
This assumes a provider key with its proper TIC prefix. Global deduplication
in the paged browser still uses the original pinned roster rules.

Remaining costs include O(N) staging writes per invalidation, filter scans,
deep OFFSET walks, and Room writer latency during the initial copy. A killed
process may leave disposable cache directories. The ExoFOP CSV cache and
the alternate list API still materialize rows, as does a single multi-event
TIC lookup. No full-device peak memory result follows from a bounded page.

Reproduce with PureTicRoomRosterTest under Robolectric API 36. Tests cover
47 winners over 4 result pages with a physical read size of 3, deletion-range
clamping, multilingual search, null periods, ties and brightness. An additional
observer test uses 18 signals at a single TIC, changes filters and inserts a
matching row without the legacy observer. These are synthetic Room fixtures.

## Filter transition and navigation

Filtering now emits an explicit loading state for the requested filter before
reading the matches, rather than leaving the previous list in a ready state.
The view model accepts a page-navigation request only when the displayed page
belongs to the current filter and is ready. This prevents a late tap from
moving a new search to a later page using the old result count. The scroll
anchor observes loading transitions even when the new result clamps to the
same offset. The Room regression verifies loading and result identity across
a real filter change and subsequent invalidation. It does not certify scroll
position visually on a device.
