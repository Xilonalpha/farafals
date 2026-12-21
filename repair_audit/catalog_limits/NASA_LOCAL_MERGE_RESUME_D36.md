# NASA Exoplanet Archive: durable local merge recovery

The existing archive refresh entry point still downloads all PSCompPars, TOI
and Kepler cumulative pages and checks each table's coverage and ordering.
Unfinished remote scans are discarded; this change does not replay pages
from several remote sessions without a provider snapshot token.

After all three source tables have passed these checks, SINTESYS fsyncs a
bounded, SHA-256-verified receipt with the acquisition timestamp, exact raw
counts, per-table byte lengths and digests. If local merge/index/publication
is interrupted, a later refresh can reuse only this complete verified cohort;
the transient SQLite index is rebuilt from the sealed files. A corrupt,
unsealed, superseded or more than 24-hour-old receipt cannot replace the
published archive. Publication removes the receipt. A recovered run is
shown as cached with the original retrieval time, not as fresh/live TAP data.
The existing user-triggered refresh stays the entry point; no WorkManager
scheduler or range downloads were introduced.

Official NASA synchronous GET probes used one row per table and returned
HTTP 200 and JSON on all three. No ETag or HTTP range support was observed
in those responses. TOI supplied rowupdate/release_date, but applicable
per-source columns were not present across all three tables; row dates
would not be a transaction token in any case. [NASA TAP source
documentation](https://exoplanetarchive.ipac.caltech.edu/docs/TAP/usingTAP.html).

SIMBAD: official Strasbourg TAP availability/capabilities and VOTable sync
each returned HTTP 404 in this run; the official CfA and IDIA mirror probes
did not produce HTTP headers before the probe timeout. This is not a
catalogue exclusion. The already-validated, separately labelled Sesame named
position fallback is unchanged. [CDS service status](https://simbad.cds.unistra.fr/).

Regression fixtures are synthetic persistence tests, not astronomical
measurements: completed cohort resume retains the raw counts/old timestamp,
rebuilds the TOI index, and preserves rejection of corruption, incomplete
receipts and obsolete cohorts.

## Archive and Dashboard follow-on

The production Archive refresh requests a disk presentation. The published
JSON is written and verified as a stream against the SQL-index-backed merge;
the refresh receives only count, generation and per-table metadata. The
legacy compatibility snapshot remains explicit and separate. A test sets
the legacy materialization allowance function to fail if consulted during
the new publication, seeks to the tail and confirms interrupted replacement
retains the original bytes. This removes single-population rehydration from
the Archive refresh; it does not change remote TAP paging or upstream Pure
TIC hydration.
