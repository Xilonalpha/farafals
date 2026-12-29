# Frozen SINTESYS pending-intake crosswalk

Base 48136a9. This is a routing index, not a bulk disposition. It preserves all 976 pending IDs: 562 GROUP_ONLY with 57 distinct intake range labels, and 414 INDIVIDUAL. The assigned subsystem uses shared description first for grouped rows and individual wording for individual rows. 678 rows have exact lexical source/test/utility basename anchors in the current Git tree; 298 have no direct basename anchor. Anchors are navigation hints, not verification, and GROUP_ONLY anchors apply to the entire group, never to an individual SCI entry. Do not invent missing per-ID details. All original registry verdicts are unchanged in the crosswalk.

| First review owner | Group-only | Individual |
|---|---:|---:|
| Android / release / UI | 58 | 15 |
| Catalogs / persistence / transport | 65 | 64 |
| Export / provenance / verification fixtures | 11 | 147 |
| Hunter / photometry / transit | 358 | 44 |
| Observatory safety | 43 | 6 |
| Science models and ingest | 18 | 80 |
| Manual source routing | 9 | 58 |

## Targeted source review, separate from lexical routing

- SCI-383: active A4 evidence-label contradiction confirmed on this base. The residual/error bands are assigned in PlanetarySpectralAnomalyService.kt:150–190. The same service labels the comparison descriptive and covariance/line-spread unmodeled, while the actual value at JwstTransmissionSpectroscopyView.kt:757 used the domain enum label “Descoperire Majoră (S/N > 5σ)”. An isolated patch changes only the rendered classifications, not calculation, thresholds, or state enum cases. New source-contract checks exercise the actual wiring and all four resources; existing engine acceptance is not rerun here. Remains pending actual Android output.
- SCI-378: static tracing in UnvettedHuntRepository.kt:29–75 finds only modeled O-C curated examples constructing TtvObservedTransit in production, all with explicit input scales; DeepHuntScreen.kt:508 distinguishes the approximate null test from companion confirmation. This does not independently verify the curated numerical scales or prove runtime presentation, so leave the original item pending.
- SCI-379: the historical property name remains, but its visible DeepHuntScreen.kt:649 text is “Follow-up bottleneck” and current literals in UnvettedHuntRepository.kt:150–174 describe publication status and practical constraints rather than claiming NASA intent. This is narrow static evidence, not a runtime verdict.
- SCI-384: PlanetarySpectralAnomalyService.kt:359–384 and JwstTransmissionSpectroscopyView.kt:527–548 distinguish successful empty lookup from unavailable lookup in text. The green/FiberNew styling on non-present states could be improved but is not evidence that the actual status says “new discovery”; leave unresolved other display routes and do not expand scope.
- The other 972 entries are routing-only, not individually adjudicated, and cannot be declared defect-free. “Pending reconciliation” alone is not a frozen A1–A7 blocker; closure still requires the already agreed finite acceptance evidence.

Reproduce: python3 reconcile.py PATH_TO_EXACT_CHECKOUT PENDING_CROSSWALK.tsv
