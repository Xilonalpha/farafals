# TRICERATOPS archived input marginal-evidence convergence diagnostic (negative result)

Exact research-only [run 51808450579](https://github.com/Xilonalpha/farafals/actions/runs/51808450579), [job 160167650125](https://github.com/Xilonalpha/farafals/actions/runs/51808450579/job/160167650125), commit `4fa838d9fbc5452373e0d3fa530ee7aef67a6dec`. Workflow succeeded; six numerical/index provenance regressions succeeded. Preregistered numerical convergence **failed** (3/15 scenarios per arm, 0/5 affected contrasts, whole-model prerequisite false). The protocol and exact original-wheel/archived-input pins are in `research/fpp-evidence-convergence-v1/`. The sole source is one previously public derived primary-only light-curve input, TOI-1235 b, not a population or new astronomy acquisition.

`RESULT.json` is the exact original aggregate bytes from Actions artifact **17856389198**, whose ZIP was independently downloaded and checked: 16,644 bytes, SHA-256 `91be0294d7d3008be17608d1bd120d88be9b3209b9246f09e7bccdaf04fc40ed`; one member `result.json`, CRC verification passed; member 60,903 bytes, SHA-256 `d8579880076a04fb3bd85398c6a5611919df9202cfeb473786da9fd677136024`. We preserve those bytes unchanged under the uppercase filename. Independent recomputation of every one of the 30 per-scenario numerical gates and five paired ranges from the saved numerical metrics matched the reported values.

Twelve arms (two historical pairs of 10,000 draws/scenario/arm, four fresh pairs of 100,000), total 840,000 draw slots/scenario. All six pairs passed original draw-order checks, equal paired RNG state, exact unaffected raw integrands, and original affected retained-weight checks; both old baseline errors were exactly 0. No provider requests, no raw FITS reopened, no serialized raw weight vectors. Three child and one socket import-time audit attempts denied; zero nonimport attempts. Counts are simulated draw slots, not counts of independent astronomical targets. The 10k/50k/100k prefixes of each fresh full vector are dependent nested diagnostics, not independently drawn experiments.

## Historical DEB discordance (10,000 draws per arm)

| Seed | Legacy finite draws / ESS / max mass / top10 mass | Unobserved finite draws / ESS / max mass / top10 mass | Legacy → unobserved log evidence | Δ raw log evidence |
|---|---|---|---|---:|
| 93731 | 18 / 1 / 1 / 1 | 861 / 1.1491152 / 0.9311203 / 0.999998467 | −9400.7551433 → −131.66234195 | 9269.0928013 |
| 93732 | 16 / 1 / 1 / 1 | 795 / 2.0973416 / 0.5482599 / 0.999999990 | −163.6950401 → −136.5185279 | 27.17651223 |

Both original evidence sums are numerically dominated by one draw (ESS 1). The unobserved-secondary treatment adds finite weight support, but the integrals remain acutely concentrated. This is direct numerical evidence of inadequate Monte Carlo resolution, consistent with the earlier enormous seed discrepancy; it does not prove that weight concentration explains every physical mismatch.

## Four new 100,000-draw seed pairs

Ranges are min–max across the four new seeds at full budget, and logZ range is maximum minus minimum across seeds. ESS is an empirical normalized-weight diagnostic, not independent observations or validation.

| Scenario | Legacy ESS | Unobserved ESS | Legacy logZ range | Unobserved logZ range | Stable legacy / unobserved |
|---|---:|---:|---:|---:|---|
| TP | 163.59930–175.88427 | 163.59930–175.88427 | 0.14788 | 0.14788 | yes / yes |
| EB | 1.00000–2.11751 | 1.00035–1.99738 | 16.09842 | 9.60344 | no / no |
| EBx2P | 1.00000–5.91132 | 1.00000–5.91132 | 31.32559 | 31.32559 | no / no |
| PTP | 162.15111–191.90714 | 162.15111–191.90714 | 0.12521 | 0.12521 | yes / yes |
| PEB | 1.00002–3.43351 | 1.00000–1.99876 | 16.20636 | 19.15047 | no / no |
| PEBx2P | 1.00000–2.93165 | 1.00000–2.93165 | 14.55145 | 14.55145 | no / no |
| STP | 32.36038–51.90890 | 32.36038–51.90890 | 0.17315 | 0.17315 | no / no |
| SEB | 1.62365–4.09756 | 1.00000–1.89714 | 1.28814 | 6.78773 | no / no |
| SEBx2P | 1.00000–1.07870 | 1.00000–1.07870 | 26.55095 | 26.55095 | no / no |
| DTP | 156.84686–186.86234 | 156.84686–186.86234 | 0.22600 | 0.22600 | yes / yes |
| DEB | 1.00001–2.48842 | 1.00384–2.50248 | 10.49302 | 4.97725 | no / no |
| DEBx2P | 1.00026–1.36596 | 1.00026–1.36596 | 13.70147 | 13.70147 | no / no |
| BTP | 2.92043–7.44289 | 2.92043–7.44289 | 3.37523 | 3.37523 | no / no |
| BEB | 2.68985–4.80217 | 8.55977–21.52340 | 1.14971 | 0.70313 | no / no |
| BEBx2P | 7.65705–11.40830 | 7.65705–11.40830 | 0.34038 | 0.34038 | no / no |

| Scenario | Finite legacy → unobserved (min–max) | Max mass legacy → unobserved | Top 10 mass legacy → unobserved | Paired Δ logZ across seeds (min–max) |
|---|---:|---:|---:|---:|
| EB | 245–276 → 8250–8361 | 60.282–100.000% → 52.115–99.983% | 97.011–100.000% → 99.979–100.000% | 26.87596–33.37094 |
| PEB | 241–273 → 8205–8399 | 34.723–99.999% → 52.720–100.000% | 99.740–100.000% → 98.475–100.000% | 11.79800–47.15484 |
| SEB | 294–334 → 5123–5439 | 33.717–75.114% → 61.834–100.000% | 99.994–100.000% → 100.000–100.000% | 21.21024–28.16878 |
| DEB | 239–259 → 8073–8319 | 53.573–100.000% → 52.840–99.809% | 99.900–100.000% → 99.955–100.000% | 23.64664–31.71156 |
| BEB | 6384–6599 → 8375–8671 | 26.412–57.261% → 11.076–24.072% | 99.490–99.971% → 60.000–76.084% | 0.86659–1.57381 |

The most diagnostic contrast is DEB: legacy ESS remains about 1.000008–2.48842 and treated ESS 1.00384–2.50248 despite the finite-draw count increasing from 239–259 to 8,073–8,319. Legacy and treated four-seed logZ ranges are 10.49302 and 4.97725; the paired difference spans 23.64664–31.71156 (range 8.06492). Even BEB, the closest contrast, has paired range 0.707218 above the preregistered log(2)=0.693147 threshold. No affected contrast met all predetermined criteria. Rounding in these tables is presentation only; use RESULT.json for exact metrics.

## Scientific status and stopping decision

The one finite preregistered experiment establishes numerical inadequacy of many scenario-evidence integrals on this archived input, including after correction of the unsupported secondary eclipse censor. It does not establish a converged astrophysical effect, false-positive classification, measured full secondary-window coverage, valid astrophysical priors, absence of contamination, or independent detection. FAP, FPP and NFPP are null. No probability is activated or transferred. Preserve the negative result and stop this finite same-method repetition. A different sampling/estimation strategy would require separate mathematical and physical justification and preregistration before any new experiment; no increase of the same draw budget is warranted by this result alone. Original science/protected/production scope unchanged; no APK, sign, publish or branch modification beyond research evidence custody.
