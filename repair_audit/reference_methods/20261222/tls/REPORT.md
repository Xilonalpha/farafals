# Published TLS stellar-prior arm, same Kotlin input and fixed holdout

This supplements (does not repeat) REFERENCE_TLS_WOTAN_PANEL.md. That run
used solar stellar parameters and a local interval around a BLS seed after
combining two discovery sectors. This run uses the exact grouped-trend
native A cadences/error bars of the current Kotlin replay, both the solar
upstream default and independently published host mass/radius. It uses
the same broad requested domain and disjoint time segments as Kotlin
(TOI-431 short .35–.60 d, A S5 and B S6; TOI-519 standard .60–12.2273 d,
A S7 and B S34). Periods, stellar priors and bounds are separate; literature
period or epoch is NOT passed to TLS. Archived products and A/B paths are
in inputs.tsv; both sides SHA-verified during read. TLS A coordinates are
written and hashed before the existing Kotlin holdout opens B flux. Exact
same predictor and this frozen time split, but distinct method-derived
timing/width and actual grid coverage. No B alignment/choice and no tuning.

| Target | TLS arm | Best period | A depth ppm | Actual TLS grid days | Frozen Kotlin B evaluation |
|---|---|---:|---:|---|---|
| TOI-431 b | Solar | unavailable | unavailable | empty | not evaluated |
| TOI-431 b | Stellar 0.78 M☉, 0.731 R☉ | 0.490122418 d | 346.47 | .425650–.599617 (551) | 28/42, one control; fails |
| TOI-519 b | Solar | 1.265058643 d | 117480.41 | .601419–8.151536 (2003) | 0/19, 0 controls; fails |
| TOI-519 b | Stellar 0.3398 M☉, 0.3578 R☉ | 1.265145390 d | 117773.35 | .600212–8.151536 (3910) | 0/19, 0 controls; fails |

Kotlin baseline same observations: TOI-431 0.490028702 d, 313 ppm, B 27/42
and one positive control. TOI-519 1.265399181 d, 107,860 ppm, B 0/18 with
zero controls. Both remain unvalidated. TLS's n_transits_min/observation span
reduces the TOI-519 maximum relative to the Kotlin plan; it is not an
equivalent search. At 592 cycles, the TLS stellar TOI-519 period is ~74.24
minutes early relative to the reference period **from period error alone**,
more than the 52.12-minute proposed full width; solar is ~148.19 minutes
early. This does not substitute catalog ephemerides into the predictor.

Grid-only counterexample: TLS 2.0 implements an assumed minimum distance
of 3 stellar radii. For TOI-561 a 55-day geometry-only window over .30–.60 d
with Weiss's 0.805 M☉ and 0.832 R☉ produces a nonempty grid (491 points),
minimum .508709851 d, still excluding published .446578 d; solar grid empty.
A stellar prior repairs a real missing domain for TOI-431, but does not
remove the upstream geometric constraint. No TOI-561 FITS reprocessed in
this arm; this is a source/geometry diagnostic only.

Upstream package: [TLS 2.0](https://pypi.org/project/transitleastsquares/2.0/),
wheel SHA-256 6033521f5167d265991e4e7f3e5be0763a956b5550dd3511d55d11e77fb31bfa,
MIT LICENSE included (not the whole wheel); Python 3.12, same pinned
reference requirements in SINTESYS. Installed grid.py SHA b08f608dd714d93c5070779451c6289d977a97bb2d316eefce775c4f8076a3ae.
Sources: [TLS paper](https://doi.org/10.1051/0004-6361/201834672),
[Osborn et al. TOI-431](https://elib.dlr.de/144704/1/stab2313.pdf),
[Hartman et al. Table 7 TOI-519](https://research-repository.st-andrews.ac.uk/bitstream/handle/10023/33315/Hartman_2023_AJ_TOI-4201b-5344b-transiting-giant-planets_CC.pdf?sequence=1),
[Weiss et al. TOI-561](https://doi.org/10.3847/1538-3881/acad83).
TLS SDE and Kotlin SDE are not directly comparable; no local FAP or
threshold assessment. No production integration warranted by these tests.

Reproduce from common scratch root, with the parent's corrected engine
source slice, same pinned FITS and Kotlin compiler:

    T=hunter-upstream
    R=hunter-compare/app/src/main/java/com/synthesis/engine/xilon
    compare-out/bin/kotlinc/bin/kotlinc -include-runtime -d "$T/reference-inputs.jar" \
      compare-out/CorrectedEngine.kt "$T/ReferenceInputs.kt" \
      "$R"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
    java -Xmx610m -jar "$T/reference-inputs.jar" "$T/inputs.tsv" EXPORT_A "$T/data"
    "$T/venv/bin/python" "$T/upstream-tls.py" "$T/data" > "$T/tls-a-rerun.tsv" 2>"$T/geometry.log"
    cmp "$T/tls-a-frozen.tsv" "$T/tls-a-rerun.tsv"
    java -Xmx610m -jar "$T/reference-inputs.jar" "$T/inputs.tsv" CHECK_B "$T/data" "$T/tls-a-rerun.tsv" > "$T/tls-b-rerun.tsv"
    cmp "$T/tls-b.tsv" "$T/tls-b-rerun.tsv"

Both output tables replayed byte-identically on the same host.

Independent compiled-production cross-check: using the full Gradle debug Kotlin
classes at 396b20f (science sources intact from bee2ae0), compile
ProductionReferenceInputs.kt with -Xfriend-paths pointing to those classes,
including the existing Gson, Retrofit, OkHttp, Coroutines and javax.inject jars
on classpath. Run its EXPORT_A and CHECK_B entrypoints with the same arguments
as above. Both exported A arrays and B result TSV were byte-for-byte identical
to the source-slice experiment; production-b.tsv is the actual full-engine replay.
