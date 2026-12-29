# Investigation EONET and large-scope coverage

Base: `6ef314d5d60b1eb94c907cce3e8565ca28fb0fb6`.

| Path at base | Existing limit | Disposition |
|---|---|---|
| SynthesisRepository.kt / fetchNasaEonetEvents | 15 events | Removed: uses `status=open` and an explicitly bounded inclusive 30 UTC-date query, no `limit` parameter. |
| InvestigationCatalogPaging.kt:9,41 | Gaia 20,000 observations | Still an explicit memory/Room/analysis materialization limit, not a Gaia provider restriction. No data are imported as complete once exceeded; persistent staging, batched analysis/export and a recovery cursor are still needed. |
| InternationalCatalogAudit.kt:52,56,133 | TOP 51 / retained 50 | Positional evidence already reports `TRUNCATED_POSITIONAL_RESULTS` and is not sufficient for an exclusion. Different providers use different models and overflow markers; complete facet queries and response validation remain open. |
| InvestigationHorizonsTable.kt:3,24 | Horizons 20,000 rows | Still explicit fail-closed memory limit because JSON result and investigation are materialized. Time/units can differ by mode. Split ranges safely only after deduplicating boundary epochs and checking original time scale, cadence and reference frame on every segment. |

EONET v3 documents inclusive UTC calendar dates, a separately optional result limit,
currently-open status, and no cursor or count API: [NASA documentation](https://eonet.gsfc.nasa.gov/docs/v3).
A successful result means all unique, in-scope events in the returned provider
response passed validation, not all natural events worldwide. An event can carry older
geometry samples alongside a recent observation, so the record picks the most recent
sample within scope and retains its date/position/magnitude together. NASA API event
IDs, validated open status and source identity are preserved; absent magnitudes and
non-point shapes are not replaced with synthetic numbers or centroids. Feed errors or
contract violations are surfaced as unavailable, not zero results.

Official NASA replay source:
`https://eonet.gsfc.nasa.gov/api/v3/events?status=open&start=2026-11-22&end=2026-12-21`.
Frozen official response captured 2026-12-21:
`app/src/test/resources/catalog_limits/eonet-open-30utc-days.json`,
reformatted without changing JSON values. Original: 137,541 bytes, SHA-256 `26f59a9a5457cd330d9abc945ef4e5dc366331fc7e57f337b3ae576ba583a008`.
Fixture SHA-256: `03fe17b2304a05589b51c55e818a3fd7855c48805f7e5222f31464ead2029714`.
The actual Kotlin parser imports 35 unique returned events, including Iceberg B22A
with geometry from 2026-12-18 (rather than its 2011 sample). Artificial failure
controls are separate.
