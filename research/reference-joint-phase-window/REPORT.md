# Exact joint orbital-phase window for paired TESS observations

This study quantifies a geometric component of sensitivity, not the measured detection rate. It reuses 9,978 authenticated scoped reference pairs, 836 A/B replay directories and 19,958 original product identity receipts, without new data acquisition, photometry, protected access or outcome-driven selection. The scientific reference is Kepler [KSCI-19101 window functions](https://doi.org/10.26133/NEA28), which include actual data weights and gaps. Our hull envelope deliberately ignores those gaps and is not equivalent to their measured window function.

## Exact geometry

For an interval [a,b], at least n equally spaced centers at period P can fit iff phase x belongs to [a,b-(n-1)P] modulo P. If b-(n-1)P<a there is no phase; if the residual interval length is at least P, all phases fit. Otherwise the allowed set is a circular arc, which can wrap at phase zero. Intersect the actual arcs for both observation groups, rather than multiplying marginal fractions or using the shorter span alone. For residual search also intersect with two-center possibilities in each idealized B half. All closed endpoints and zero-measure possibilities are treated explicitly. Exact integer ticks retain the original decimal timestamps, including split midpoints, without float rounding. A separate oracle enumerates endpoints and intervening open cells, counting centers by integer floors/ceilings. All 718,443 comparisons agree; two executions produced byte-identical JSON.

Current Hunter source at parent 15df854: HunterResiduals.kt Git blob 5b1f5f8fe618b4992fbe407be87021c3c34860fd defines the standard window cap min(spanA,spanB)/(n-1), n=3 main, n=4 residual, with split gate requiring at least two covered/supported centers per half. TessFitsLightCurveEngine.kt blob 6c46d3b3ccb8facf51242b8394d99a842deb64a1, predictSector(), counts in-window cadences and admits half-duration < P/8, so a partially observed transit center may lie outside the retained hull. **The center-only measure is therefore not a necessary bound for the actual gate.** We also compute a deliberately generous support-envelope upper bound by extending each interval by P/8 at each end, ignoring strict endpoints and requiring four distinct possible centers across the whole B for residual. The latter is a necessary geometric condition for fixed nominal clocks and admissible widths, not sufficient for coverage or an independent validation, and no search pruning is implemented. For the three K2 candidates the catalogue duration/48 provides a second nominal-width envelope without using their ambiguous epoch.

## Results across the 9,978 reference pairs

| Period days | Archived standard grid contains P | Both hulls 3+3 centers possible | Even max-width support 3+3 possible | Grid contains P but max-width phase empty | Residual split max-width possible |
|---:|---:|---:|---:|---:|---:|
| 0.35 | 0 | 9978 | 9978 | 0 | 9978 |
| 0.6 | 9978 | 9978 | 9978 | 0 | 9978 |
| 1–5 (1,2,3,5) | 9978 | 9978 | 9978 | 0 | 9978 |
| 8 | 9977 | 9978 | 9978 | 0 | 6145 |
| 10 | 9564 | 9083 | 9938 | 1 | 414 |
| 12 | 6865 | 414 | 7731 | 573 | 414 |
| 15 | 414 | 414 | 892 | 0 | 414 |
| 20 | 414 | 414 | 414 | 0 | 0 |
| 30 | 0 | 0 | 0 | 0 | 0 |

For 12-day clocks, the full-center geometric phase fraction over all pairs averages 4.15%; the very generous max-width upper envelope averages 14.91%. For 10-day clocks these figures are 28.18% and 59.12%. The difference highlights why an epoch-independent span cap and actual phase geometry are distinct. At 12 days, 573 pairs have an archived standard search grid containing the period yet lack even a common phase with the max-width envelope. Conversely, 1,439 have a period above their archived standard grid cap but some phase in that deliberately broad envelope; these are not demonstrated detectable planets, and not necessarily artificial rejection because full coverage, actual transit duration, masks, and alternative search families are unverified. At 0.35 days the standard grid starts at 0.6; this is not a claim that the separate short/exploratory lane fails to search. At 5 days the center-only residual split reduces the geometrical phase measure despite the 4+4 hull requirement being possible throughout; exact full results include fractional and zero-measure distinctions.

For the three archived K2 transiting candidate events in the previous study, **two lack any common phase even in the generous max-width envelope**. Their nominal periods are above the raw span cap; requiring a 3+3 independent observation in those original sectors is physically infeasible at the exact catalogue period under this definition, even before noise and actual gaps. Only one has a nonempty common phase. Expanding by actual published durations rather than the maximum leaves the same one of three; none is declared a validated transit. Thus extending the period grid alone cannot recover those two cases under the unchanged independent-repeat policy. Additional observational coverage or a separately validated non-periodic/single-event scientific pathway is needed, not relaxed confirmation.

No FAP/FPP/NFPP, no sensitivity calibration, no certified null, no altered search or promotion thresholds. The phase measures are geometric fractions of a fixed nominal period and finite hull, not astrophysical probabilities. The study distinguishes a real observation/validation limitation from search-engine sensitivity at short periods, where the full-center envelope admits every phase in the tested period range. Exact reproducibility uses the existing reference-only archive and source hashes pinned in PLAN.json and previous K2 audit. No identifiers exported.
