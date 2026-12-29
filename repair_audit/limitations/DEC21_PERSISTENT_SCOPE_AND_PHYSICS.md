# Durable catalogue reads, exact metadata scope and frozen validation

Continuation from `d36d104`. Local tests and replay evidence do not replace
Android instrumented execution, live providers or project closure.

## Production changes

- [Mixed chart](MIXED_DISK_CHART.md): reopen the verified, complete seek index
  without rebuilding the SQLite join when the exact captured input scope
  is unchanged. The source and derived artifacts remain checksummed;
  corruption and canceled replacements are tested. Integrity verification
  streams bytes, not the full decoded population.
- Official NASA-only dashboard and blank ALL browser use a persistent seek
  index for the pinned full publication. A per-record index receipt covers
  ordinal plus row bytes; exact aggregates are recovered from the complete
  source. Same-generation replacements invalidate the index. Linear source
  hashing is used where inode/change-time is unavailable. Arbitrary search
  predicates still scan exactly; there is no new population cap.
- [NASA merge recovery](../catalog_limits/NASA_LOCAL_MERGE_RESUME_D36.md):
  an interrupted **local merge** can resume from a complete, verified
  three-table acquisition. It keeps original acquisition time and is
  presented as cache. Partial network imports are not combined because TAP
  did not expose a compatible immutable snapshot token in the actual probes.
  Established storage guards and source-specific completeness checks remain.
- [TESS plan space](../planet_hunter/TESS_CHRONOLOGICAL_SPACE.md): report
  the exact arbitrary-precision count and stable ordinals of admissible
  **metadata** combinations, without sampling or traversing earlier plans.
  This does not claim that all of them ran or are independent.
- [SIMBAD evidence](../catalog_limits/SIMBAD_INVESTIGATION_DISK_AND_SESAME.md):
  the cached official Sesame named-position route remains separate.
  Primary TAP capability/availability/table requests did not return valid
  coverage and the tested mirrors did not provide a valid alternative.

## Research, not promoted to live acceptance

- [Kotlin coherent shadow](../planet_hunter/KOTLIN_COHERENT_SHADOW.md):
  common period/phase/depth with separate discovery-sector baselines.
  On five held-out target/sector pairs across 15 pinned FITS, the bright
  WASP‑19 b S89 case improved from 0/35 to 36/36 in the unchanged independent
  validator, without shifted controls. The other cases are still partial,
  control-blocked or inconsistent in depth. This is not a validated survey
  selector and has no live caller.
- [Mutual occultation](../planet_hunter/MUTUAL_OCCULTATION_CONTROL.md):
  finite exposure and union of silhouettes on a limb-darkened star.
  Synthetic overlap realizations in real TESS PDCSAP preserve the difference
  between temporal coincidence and geometric concealment: exactly hidden
  silhouette adds zero. No measured companion or detection limit is claimed.
- [Kepler‑47 finite-exposure prediction](../planet_hunter/KEPLER47_FROZEN_OCCULTATION.md):
  measured later PDCSAP was descriptively more consistent than flat for
  two b windows and less consistent for four; one b model had no sampled
  occultation. One c window is descriptive evidence only. Early parameters
  are frozen and correlated noise and joint orbital inputs remain open.

`inventory.py` emits one fingerprinted status per production Kotlin file.
`semantic-receipts.tsv` binds actual but narrow review claims to exact file
bytes. On source edits the old receipt cannot claim current review. This is
not an assertion that all Kotlin files or all astronomical sources were
individually reviewed. Each scoped row explicitly retains an open question.
No production thresholds, FAP, signing or publishing is changed.
