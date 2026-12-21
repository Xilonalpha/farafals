# Kotlin common period/phase shadow benchmark

No Hunter runtime caller, settings, candidate model, calibrated probability or production threshold has been changed. `HunterCoherentShadow.kt` is a Kotlin source-set implementation invoked by a deliberately separate replay. It returns a shadow fit or a typed abstention, never a production candidate. None of the observed scores can establish a false alarm rate.

## Model and constraints

Use the repository's existing production Kotlin BLS as a blind one-sector seed (native detrending, 16,384 points). Search a shared period, phase and duration on **two** discovery-only FITS products within a ±0.3% neighborhood of that seed, clipped to the frozen broad band. No published period or epoch is supplied. For each phase box the conditional least-squares model has two independent sector baseline constants, and one nonnegative common depth. Let W be inverse-variance weight, subscripts i/o indicate in/out of the box, and Y be the weighted flux sum. Profiling each baseline, the information and right-hand side are respectively I_s=W_i W_o/(W_i+W_o) and R_s=W_i(Y_i+Y_o)/(W_i+W_o)−Y_i. The joint fitted depth is max(0,ΣR_s/ΣI_s), and the quadratic objective improves by max(0,ΣR_s)²/ΣI_s. This is a fixed-phase weighted box contrast, not an estimate of significance in correlated observations.

See [Kovács, Zucker & Mazeh (2002)](https://arxiv.org/abs/astro-ph/0206099) for BLS and [Ofir (2014)](https://arxiv.org/abs/1307.7330) for transit-duration-dependent phase drift during a frequency search. The implementation uses circular 512-bin prefix sums with a grid step bounded by one fifth of the shortest fixed duration over the discovery span. It scores all allowed duration/phase bins and reports a separated rival where available. Aliases outside this local band are not examined and the in-band objective difference is not confidence. If the full local grid exceeds 40,000 periods or 500 million cadence visits, the method returns `UNSEARCHED_BUDGET` rather than silently shortening the grid; these are shadow diagnostic budgets, not app coverage improvements.

Two discovery preprocessing arms were frozen: median-normalized native PDCSAP after QUALITY=0 and the unmodified production native detrending. The holdout product was not parsed until both predictions were frozen. It is analyzed with the unmodified Kotlin `predictSector` (same seed shape for the ephemeris-only substitution, then full shadow shape as a separate outcome), plus a signed inverse-variance box diagnostic with 1/8, 1/4, 1/2, and 3/4 phase shifts. These signed scores are not significance and the controls reuse samples. Every product's exact SHA-256, TIC, sector, cadence and PDCSAP/QUALITY provenance are checked through the replay. Input intervals are chronological and disjoint. The five known hosts are not a representative null population: GJ 367 and WASP-19 S89 are newly held out in this repository; the other three holdouts were exercised by prior methods and never used as fit inputs here.

## Results: 15 official MAST products

RAW_PDCSAP discovery arm. `EPHEMERIS` changes the time/period but holds the original production-seed depth/duration fixed. `FULL SHADOW` additionally applies the shadow shape parameters to the same unmodified validator.

| Host and A+B→holdout | Original | EPHEMERIS | FULL SHADOW | Interpretation |
|---|---|---|---|---|
| GJ 367 9+35→89 | 4/89, control 1 | 7/89, control 1 | 13/89, control 1 | Signed held-out depth 38→159 ppm, improved coherent stack, still vetoed by the production controls. |
| TOI-6255 16+56→83 | 0/101, not recovered | 2/101, partial | 1/101, partial | A discovery sector unable to seed prior standalone BLS contributes to the coherent fit, but the independent production check remains partial. |
| LHS 3844 101+102→104 | 31/48, control 1 | 37/48, control 1 | 40/48, control 1 | Discovery box depth exceeds 4,000 ppm, far above the ~696 ppm reference; no validated physical depth. |
| TOI-6324 77+78→85 | 1/68, control 1 | 4/67, control 1 | 4/67, control 1 | Counterexample to treating a stronger coherent fit or improved period as sufficient. |
| WASP-19 9+36→89 | 0/35, control 1 | **36/36, repeated, control 0** | **36/36, repeated, control 0** | Bright known planet control. Production sector validator passed in the replay; not an app notification, a discovery or calibration. |

The NATIVE_DETRENDED arm gives the same repeated status for WASP-19; exact fit, status and all four signed controls for both preprocessing arms are in `kotlin-coherent-results.tsv`. Coverage counts refer to the unchanged validation helper, not independent samples. This suggests timing coherence is relevant for some known hosts but cannot exclude false detections. In particular no threshold relaxation, shadow fallback, new percentile or probability is warranted on these five selected targets. Current shadow scope still lacks an independently adjudicated null population, stopping/completeness calibration and end-to-end Android verification.

## Reproduce

From the repository root with Kotlin 2.2.21 and a JDK:

```sh
python3 repair_audit/planet_hunter/replay-kotlin-coherent.py /tmp/local-fits --self-test
python3 repair_audit/planet_hunter/replay-kotlin-coherent.py /tmp/local-fits
```

The JVM wrapper compiles the _actual_ Kotlin shadow source and an extraction of the production parser, detrending, BLS and independent validation. The synthetic self-test exercises two distinct offsets, correct seed-phase recovery, independent flux and flat/off-phase controls, reverse chronology, and budget/invalid-seed abstentions. Native Android runtime, worker/UI, release CI and new FAP are not part of this test.
