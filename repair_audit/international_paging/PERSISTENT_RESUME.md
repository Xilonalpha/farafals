# Persistent international positional catalogue progress

The real vetting entry point uses an app-private, no-backup journal bound to
provider, mirror URL, table, ordered field schema and exact cone query. Each
acknowledged page is synchronized and published by atomic rename. Its SHA-256
covers the exact response text, request URL, source endpoint, original retrieval
time, ordinal and the previous page digest. On restart the entire reachable
prefix is read and revalidated against strict monotonic provider keys, table
schema and the expected continuation URLs. A corrupt or uncommitted suffix is
ignored and refetched from the last acknowledged key. Different mirrors are
never combined. A validated incomplete prefix is returned explicitly if a later
page fails.

New invocations of the same scoped vetting request prefer the saved mirror and
continue after its verified cursor. Each invocation fetches at most 20 new pages
plus a first-page revalidation when resuming (one extra refresh page is possible
when rotating an expired completed result). That is an execution slice, not a
cumulative result ceiling; the current code does not schedule an automatic
background scan. It returns NEXT_SLICE_AVAILABLE and the last accepted key.
If storage falls below the write reserve, it stops without advancing the cursor.
Completed checkpoints are reused for 15 minutes with original timestamps and
restored-page counts. A changed initial page or ASU dataset header starts a new
sweep, retaining the previous one separately, not merging its rows. The
first-page guard is evidence against obvious catalogue changes, not transaction
isolation for mutable providers. A completed scope or atomic journal cannot
establish astronomical identity or catalogue exclusion.

Verification:
- Kotlin JVM unit checks cover more than 20 pages across fresh calls, saved
  continuation keys, original timestamps, completed cache, corrupt suffix repair
  and a changed first page with no incompatible row merge.
- Official CDS notice confirms the Harvard SIMBAD TAP mirror dataset cutoff
  (https://simbad.cds.unistra.fr/). Initial ordered TOI-700 cone probes: main CDS
  mirror returned HTTP 404, IDIA HTTP 503, Harvard and ESO ObsCore timed out at
  35 seconds. These results do not validate live SIMBAD/ESO continuation or
  imply absence of records. ESO programmatic TAP documentation:
  https://www.eso.org/cms/eso-data/programmatic-access.html.
