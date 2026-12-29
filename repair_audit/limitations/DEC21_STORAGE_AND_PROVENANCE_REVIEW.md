# December 21: storage and sector-provenance review

Baseline: `cca340c0274fc4e2780881d0abb6d7f1c88110fd`, integration-rc123.
This is a release-candidate review, not a whole-file proof, scientific discovery
claim, calibrated FAP, or authority to publish. The byte-pinned companion
ledger gives the invariant and unresolved question for each inspected file.
Room schema, table-level intent, and callers must be reviewed together.

## Scope of the Room review

The current database registers ten Room entities. The row contract for PureTIC
is (TIC, sector, name, provider key); historical migration 10→11 preserves
old records with an empty provider key, not an invented key. Exoplanet cache
is keyed by provider and TOI, not host TIC. Discovery snapshots retain a
separate autoincrement identity, while investigation-backed anomalies use a
composite identity and a parent cascade. Investigation deletion also checks
other dependent tables before deleting the parent. These are SQL/source
observations, not a migration or device execution receipt.

The existing full list flows in DAO methods remain open where a consumer
actually loads the complete list. In particular, bounded mixed Archive
presentation does not remove all upstream source flows. Cache retention
priorities, indexes, or key sizes are not the same as source completeness.
Historical entity conversions deliberately withhold unknown mass provenance,
but not all transformation details are structured or lossless; unresolved
issues are enumerated per file in the ledger.

## TESS geometry and archived identity

The prior geometry code accepted a multi-sector claim if just one integer in
the string fell in a heuristic footprint. It could also parse unrelated
integers such as a TCE identifier. The parser now accepts explicit sector
tokens, intervals, and the application's sector-list display. A redundant
list of decorated codes must agree with the explicit list. Claims that
contain publisher text or a geometric-estimate suffix are not accepted as
archive identity. Every explicitly listed individual sector must be included
in the estimate. A DV search interval is checked only for geometric
intersection; it is not evidence that any particular sector was observed.
This check is bounded by the estimated set, not the interval endpoints.
Contradictions are review flags, not proof that the telescope did not
observe a target.

A verified-header assertion plus one SPOC light-curve file name must match
the exact TIC and single sector. A filename by itself does not verify FITS
content, nor can one product verify several sectors. No Hunter gate,
period threshold, signal acceptance threshold or FAP was changed. The
current XILON ViewModel does not supply a verified archive-header receipt to
the pre-report validator; this guard does not promote its results.

Primary product references: [NASA TESS documents](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html)
and [MAST TESS data products](https://archive.stsci.edu/missions-and-data/tess).
The actual mosaic/camera coverage is not established by the approximate
legacy formulas or reference-target fixtures used for regression.

## CI observability

Public GitHub REST was queried for the exact baseline SHA and all jobs, with
`per_page=100` on each run. At the first check on December 21, all 9 runs
and 59 jobs were queued, including all 35 visual jobs. The jobs endpoint
does not disclose the reason for runner assignment delays. There was no
executed failure to diagnose on that SHA at that check. Existing workflows
and tests were neither cancelled nor disabled.

## Candidate-level coverage and science

Hunter persists the selected FITS plan and separately labels a completed grid,
paused intervals, unexecuted observation plans and TICs outside the seed
intersection. Official S97 and S98 indexes have 22,970 distinct TICs across
both; 3,022 occur in both, 67 in the eclipsing-binary exclusion catalog and
2,955 remain eligible under the current selection rule. These are counts,
not observations processed. The upstream indexes are still loaded in memory.

The six-target [independent coherent replay](../planet_hunter/KOTLIN_COHERENT_CONTROL_PANEL.md)
and [frozen TOI-270 shapes](../planet_hunter/TOI270_FROZEN_SHAPES.md)
remain research-only. The quarter-period alias of a known eclipsing binary
shows why better shape agreement and clean phase controls cannot on their
own establish planet identity. TOI-270 tests include poor recovery of c
and no nominal sampled overlapping transit in the two holdout sectors.

Mixed Archive no longer allocates the combined list for rendering. The
singleton Pure TIC stream still hydrates on construction, and deduplication
and worker callers consume its latest list. Removing it safely requires
streamed transaction-pinned Room reads plus persistent logically deduped
keys and seed suppression; a naive physical row cursor would change
precedence where legacy logical and physical identities differ.
