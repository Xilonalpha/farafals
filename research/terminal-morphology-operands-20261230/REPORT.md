# Actual Hunter odd/even and secondary morphology operands

The exact actual Kotlin worker capture (run 52846231023 on commit 61f0eba49dafdd5d1233cc97c06784c7a8891cc9) contains 216 unique morphology receipts. Original four public FITS products, exact parser/preprocessing and sealed A-mask residuals were reused. Independently computed source-series identities bind 208/216 receipts to their exact original or masked input. Sequential Python reconstruction reproduces all binary64 fields, event groups, row counts, raw estimates and the original veto return for all 208 without a mismatch. Eight cross-trend experimental receipts retain their original stored operands but have transformed inputs not reconstructed from these original arrays; no claim of independent raw-source verification or repetition of Wotan experiments for them.

The exact sources are TessFitsLightCurveEngine.kt blob 43eb0af55c906f971b8fb54661d3759a6c3fb89a, computeOddEvenAndSecondary; PlanetHunterPolicy.kt blob e133e5e7ffbc73472ee846c29c455804723a16be, passesVeto/morphologyEvidenceStatus; and HunterAlternativeCheckpoint.kt blob da17d18d9539109e5e0ff92f61175e03a1de8a68. The unchanged veto requires both finite diagnostics, odd-even <=3 and secondary <3. The measured threshold breach is not equivalent to demonstrated eclipsing-binary identity. A missing measurement is not a measured zero or a physical rejection.

| Original sealed rank morphology outcome | A (92) | B (92) |
|---|---:|---:|
| Pass | 65 | 68 |
| Unavailable only | 13 | 14 |
| Measured threshold breach only | 10 | 7 |
| Both measured breach and another unavailable diagnostic | 4 | 3 |

59 of 92 rank boxes pass morphology in both A and B. Among the 33 which do not, 19 have only missing/unavailable morphology (7 A-only unavailable, 6 B-only unavailable, 6 both); 14 have one or more measured breaches. Thus 19 cannot be interpreted as measured eclipsing-binary rejection, and none of the 14 automatically establishes EB truth. The geometry is fixed from A; no fit or optimization in B, no new promotion, no threshold change.

Other bound direct routes and original cross-trend input subroutes are separately reported; unbound transformed inputs explicitly remain unverified. These data come from two already used development fixtures with many dependent ranks, not independent samples or an estimate of sensitivity. This is additional independently reproducible actual-terminal evidence for distinguishing morphology coverage from measured veto. The whole-family terminal statistic and FAP/FPP/NFPP remain unresolved. No protected data, no new astronomical requests, no APK or production changes.
