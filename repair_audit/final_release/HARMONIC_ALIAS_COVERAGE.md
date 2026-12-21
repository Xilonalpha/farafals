# Observed harmonic alias exploration

Two isolated dip epochs only specify the mathematical aliases P = ΔT/k for positive integer k. They do not determine an orbital period or a minimum physical period. For TESS observing windows and actual coverage use [MAST](https://archive.stsci.edu/missions-and-data/tess), not nominal assumptions about interruption-free cadence. Extra independent sector timings can yield signed observed-minus-calculated values but are not sensitivity-qualified nondetections.

The former 200-index stop is removed from the observed workflow. The app preserves one recipe per pair containing the two epochs and shared archive product provenance, evaluates at most 25 aliases per displayed page and supports a direct jump to any positive representable k (Int). No unseen range has been analyzed. The selected starting index is saveable within the screen state; alias values remain deterministic from the input recipe. It is not a background survey and does not claim exhaustive coverage of the unbounded positive integers. Nominal illustrative previews are separate and expressly not observations.

The existing FITS regression keeps its original 1–200 timing test and checks the next 201–225 block separately; no index is ruled out solely by FITS coverage. Synthetic unit fixtures independently check contiguous pages and the integer representation endpoint.

## Scientific semantics

- **Reference, not uniqueness.** The listed reference is exactly the (k=1) alias; a computed semimajor axis is a model conditional on the reference period and an assumed mass. No confidence field or (100/N) heuristic is retained. The screen and saved research summary describe dip pairs, not planet candidates or detections.
- **Distinct timing inputs.** An observed pair requires finite ordered BTJD epochs from different sectors and different source products, each present exactly once in the recipe. A sector is not automatically independent noise evidence. Observational URI/sector/BTJD is printed for both seeds; pages are computable from the recipe.
- **O−C.** Predicted midtimes use the nearest integer cycle of the trial ephemeris. The signed difference is converted from days to minutes. Defining sectors, their reused product IDs, repeated third-sector IDs/products, cycles used as anchors, nonfinite values and half-cycle ties cannot contribute to the displayed diagnostics. Epoch uncertainty and full covariance are unavailable; nearest-cycle assignment near a tie is not evidence of physical recurrence.
- **Nondetections.** An observing schedule, overlapping window, or absence of a selected dip supplies no calibrated sensitivity. Nothing is ruled out or selected; the only status of a scan with no recovered usable pair is inconclusive. To reject a period would require validated depth/duration-dependent recovery at the relevant predicted epochs with real good-cadence coverage, noise/systematics, and timing uncertainty propagated. No FAP or period posterior is reported.
- **Scope.** The engine currently retains one isolated-dip estimate per sector from accepted products; an incomplete retrieval/failed product remains possible and not ranked as a nondetection. Matching multiple dips, fitting shared transit shapes/canonical epochs with uncertainties, obtaining unbiased search and holdout sets, a qualified exclusion test, and exhaustive sector coverage have not been established. The previously documented TOI-663 BLS replay tests numerical aliases, not the blind isolated-dip scanner.

Primary and official references: [Cooke et al., MNRAS 500, 5088–5097, §3](https://academic.oup.com/mnras/article/500/4/5088/5989728), period aliases and further observations using simulated TESS systems; [NASA TESS data products](https://heasarc.gsfc.nasa.gov/docs/tess/data-products.html); [MAST TESS holdings](https://outerspace.stsci.edu/spaces/TESS/pages/35094700/TESS%2BHoldings%2BAvailable%2Bby%2BMAST%2BService). The Cooke et al. simulated-coverage assumptions are not transferred to the observed SINTESYS data.

## Local evidence for this audit

All five files in `repair_audit/wasp126/toi663.sha256` were fetched from MAST and passed SHA-256 verification. A standalone Kotlin replay used the production FITS parsing, detrending, BLS and isolated-dip functions. The production alias engine was compiled unmodified from the audited source.

| TESS sector | Finite QUALITY-accepted cadences | Analyzed grouped rows | Isolated dip |
|---|---:|---:|---|
| 9 | 14,736 | 2,948 | Not returned |
| 35 | 13,683 | 3,421 | Not returned |
| 62 | 15,609 | 3,123 | Not returned |
| 89 | 18,266 | 3,046 | BTJD 3740.460129449747 |
| 100 | 16,027 | 3,206 | Not returned |

The app-equivalent isolated-dip computation therefore supplied **zero pairs from these five products**, not a nondetection of the known planets. Separately, the published-reference BLS control reproduced the sector-89/100 baseline at 356.046863466725 d and the lowest descriptive residual sum in the first 200 aliases at (k=137) (2.5988822150855837 d; O−C = −22.0056, −2.6461, −21.2646 min in sectors 9, 35, 62). All indices 1–225 were generated and none were excluded. The known-reference peak selection is not blind.

The 5 focused JUnit cases passed on the JVM against the actual alias engine. They can be repeated using `./gradlew :app:testDebugUnitTest --tests com.synthesis.HarmonicAliasPageTest`; the pinned BLS control is exercised by [the WASP-126 workflow](../../../.github/workflows/wasp126.yml). This audit did not execute the displayed Compose screen, the live discovery route on Android, or an end-to-end catalog scan.
