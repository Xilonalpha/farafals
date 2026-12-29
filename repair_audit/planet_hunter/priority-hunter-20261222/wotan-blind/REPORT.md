# Blind Wōtan search: bounded retrospective development replay, 22 December 2026

**Stop decision:** the two Wōtan A-only blind arms recover no additional planet passing the existing strict B/morphology/alias screen. No promotion change, no FAP, no newly discovered planet, no new independent validation. This is a new algorithmic experiment on a previously used development panel, not a new independent scientific population.

## Scope and provenance

The frozen manifest and preregistered protocol were hashed before acquiring A:
- manifest: 8f3436bd0cdb7d18f529ccd508356a1d2f62bba1731558ea85543fcba0afe221
- protocol: 71892d9b08ee1852c144781c8a409a9b596e6154d5e44d7fede9b09b41f0bf96
- A-only nominees frozen before downloading B: 80c2e465276762f37ddfe6557ac4a2a97431243cff1945139a0164a54389bbb6

All 30 public SPOC FITS from the prior fresh + weak cohort matched their archived SHA-256 before parsing. No B flux was made available to either period search; the *prior recorded* A/B-span bounds are pinned and do not supply timing of known signals. Each of the 15 A files used actual production WotanBiweight Java, HunterWotanReviewInput and Kotlin parser source. All 246,002 accepted A cadences have measured errors; zero additional excluded error rows. Exact original Astropy 8.0.3 used its full min-duration/span-A²-based frequency grid, fixed duration bank 20/40/80/160/320 minutes, likelihood and oversample10, the prior experiment's settings, not a raw BLS seed. Kotlin and Astropy completed 47,572 and 1,162,985 grid points, respectively. All 30 fixed A hypotheses evaluated on untouched B with production grouped trend, strict repeat, both morphology, third alias. Additional original A morphology is separately recorded. Source extraction is not full Android worker execution. Kotlin A SDE and eligibility recorded separately; no A-SDE transferred to Astropy. Full promotion is **not** asserted.

## Results (same 9 planets + 6 known EBs)

| A blind arm | Correct direct P (<1%) | + B repeat | + A/B morphology and third-alias | Known EB numerical pass |
|---|---:|---:|---:|---:|
| Previous exact Kotlin | 4/9 | 3/9 | 2/9 | 2/6 |
| Previous original Astropy full grid | 4/9 | 3/9 | 2/9 | 1/6 |
| New Wotan + Kotlin | 4/9 | 3/9 | 2/9 | 1/6 |
| New Wotan + original Astropy full | 4/9 | 3/9 | 2/9 | 1/6 |

For both new arms the two passing planets are **HAT-P-59 b and WASP-58 b**, exactly the same two as existing baseline; extra original-A morphology also passes both. Three weak planets miss correct direct identity in both arms. TOI-1235 b still fails strict B repeat (5/8 Kotlin, 6/8 Astropy); HAT-P-18 b repeats 4/4 but fails A morphology in both. Kepler-68 b and TOI-1453 b remain wrong direct peaks.

Wotan numerical EB pass is TIC178352046 in both arms; previous Kotlin and JNI numerically pass 178352046 and 294197236, previous original Astropy full grid passes 294197236. Combined OR across all arms retains both EB numerical passes with no additional matched planet. The Wotan replacement could suppress one EB in this tiny retrospective panel, but no population-specificity inference or guarantee is justified; separate catalogue/physical vetting still required. No activation nor new holdout warranted for the present no-sensitivity-gain criterion. Do not select among alternate candidates using B, treat EB pass as astrophysical origin, or count this as an independent null experiment.

## Reproduce

From repository root, use archived files named exactly as manifest at a shared data directory. Verify hashes. Equip Java21 (compiler module), Kotlin compiler embeddable 2.0.21, stdlib 2.0.21 and dependencies. Install original astropy==8.0.3 in an isolated target; this run resolved numpy==2.5.5, pyerfa==2.0.1.5, astropy-iers-data==0.2026.12.21.0.35.56, PyYAML==6.0.5, packaging==26.4. No source altered. Copy these evidence files into a clean experiment directory D; preserve frozen manifests, do not overwrite archived evidence. The archived Engine.kt is generated from current repair_audit/planet_hunter/replay-unpromoted.py source() and is an exact numerical source slice; HunterErrorSelection.kt is the production extension with only the class identifier adjusted to Engine.

Compile actual app/src/main/java/com/synthesis/engine/xilon/WotanBiweight.java to D/classes using java -m jdk.compiler/com.sun.tools.javac.Main -d. Compile Engine.kt, WotanBlind.kt, HunterErrorSelection.kt and the actual production HunterResiduals.kt, HunterTceMatch.kt, PlanetHunterPolicy.kt, TransitShape.kt, HunterThirdAlias.kt, HunterWotanReviewInput.kt using Kotlin2.0.21 compiler, no-stdlib/no-reflect, jvm-target17, classpath stdlib+classes. Run com.synthesis.engine.xilon.WotanBlindKt data manifest.tsv D > D/kotlin.tsv, first with only A files accessible. Run full-wotan-grid.py D via pinned original astropy. Run seal.py (set root directory to the clean replay D) to hash frozen nominees before opening B. Then run WotanBlindKt data manifest.tsv D frozen-nominees.tsv > heldout.tsv. Compare numeric files; host elapsed time may differ. The fetch.py archive route tries HTTPS exact sector/TIC path and MAST API fallback, SHA verifies exact bytes. In this execution all 30 acquired; two B FITS HTTP503 failures recovered on official stdatu.stsci.edu. No transfer or CI claim for device.

Sources: [Wotan v2.0 MIT code](https://github.com/hippke/wotan/tree/207f4b6ba9224daffeebd4653fc69816836da84f), [Astropy 8.0.3 BLS](https://github.com/astropy/astropy/blob/v8.0.3/astropy/timeseries/periodograms/bls/core.py), [prior independent exact scope](../../planet_hunter/independent-astropy-grid-20261222/REPORT.md). 
