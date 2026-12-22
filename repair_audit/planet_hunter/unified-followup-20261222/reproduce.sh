#!/usr/bin/env bash
# Run from repository root with prerequisites:
# Gradle 8.11.1 lib directory, exact repo's okhttp/okio jars and JDK JNI headers
# plus the downloaded original photometry / official alias indexes, verified by manifest.
set -euo pipefail
lib=$(realpath "$1"); data=$(realpath "$2"); jni=$(realpath "$3"); extra=$4; index=$(realpath "$5")
dir=$(cd "$(dirname "$0")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
sha256sum -c "$dir/engine-source-sha256.txt"
python3 - "$tmp" <<'PY'
import importlib.util,pathlib,sys
p='repair_audit/planet_hunter/replay-unpromoted.py'
s=importlib.util.spec_from_file_location('extract',p);m=importlib.util.module_from_spec(s);s.loader.exec_module(m)
out=pathlib.Path(sys.argv[1]);s=m.source();(out/'Engine.kt').write_text(s)
# Log the original predicate's components without changing its decision.
needle='''        hits >= 2 && deficit.isFinite() && deficit > 0.0 &&
            deficit >= 3.0 * sqrt(variance * inflation)'''
repl='''        val supports = hits >= 2 && deficit.isFinite() && deficit > 0.0 &&
            deficit >= 3.0 * sqrt(variance * inflation)
        if(debugTransit && !supports) {
            val k = floor((event.first().btjd - epoch)/period + .5).toLong()
            val center = epoch + k*period
            val min = event.minOf { (it.btjd-center)*1440 }
            val max = event.maxOf { (it.btjd-center)*1440 }
            println(listOf(k,center,event.size,hits,deficit/sqrt(variance*inflation),min,max,hours*30,noise*1e6,rho,amplitude*1e6).joinToString("\\t"))
        }
        supports'''
assert s.count(needle)==1
(out/'InstrumentedEngine.kt').write_text(s.replace(needle,repl)+'\ninternal var debugTransit = false\n')
PY
gcc -O2 -ffp-contract=off -fPIC -shared -I"$jni" -I"$jni/linux" app/src/main/cpp/astropy/bridge.c -lm -o "$tmp/libastropy_bls.so"
cp="$lib/kotlin-stdlib-2.0.20.jar:$lib/kotlinx-coroutines-core-jvm-1.6.4.jar:$lib/junit-4.13.2.jar:$lib/hamcrest-core-1.3.jar:$extra"
src=app/src/main/java/com/synthesis/engine/xilon
worker=app/src/main/java/com/synthesis/service/worker
compiler=(java -Xmx1g -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$cp")
"${compiler[@]}" -d "$tmp/short.jar" "$tmp/Engine.kt" "$dir/ShortNative.kt" "$src"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape,AstropyBls,HunterThirdAlias}.kt
java -Djava.library.path="$tmp" -Xmx900m -cp "$tmp/short.jar:$cp" com.synthesis.engine.xilon.ShortNativeKt "$data" "$dir/panel.tsv" > "$tmp/result.tsv"
cmp "$tmp/result.tsv" "$dir/result.tsv"
"${compiler[@]}" -d "$tmp/eventloss.jar" "$tmp/InstrumentedEngine.kt" "$dir/EventLoss.kt" "$src"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
java -Xmx900m -cp "$tmp/eventloss.jar:$cp" com.synthesis.engine.xilon.EventLossKt "$data/tess2026060005000-s0101-0000000410153553-0303-s_lc.fits" "$data/tess2026086090000-s0102-0000000410153553-0304-s_lc.fits" > "$tmp/eventloss.tsv"
cmp "$tmp/eventloss.tsv" "$dir/eventloss.tsv"
"${compiler[@]}" -d "$tmp/transport.jar" "$worker"/{HunterResumableTransport,HunterMastArchiveRoute,HunterMastIndexCache}.kt "$src/PlanetHunterPolicy.kt" app/src/test/java/com/synthesis/{HunterMastArchiveRouteTest,HunterResumableTransportTest}.kt "$dir/IndexMirrorReplay.kt"
java -Xmx600m -cp "$tmp/transport.jar:$cp" org.junit.runner.JUnitCore com.synthesis.HunterMastArchiveRouteTest com.synthesis.HunterResumableTransportTest
java -Xmx400m -cp "$tmp/transport.jar:$cp" com.synthesis.service.worker.IndexMirrorReplayKt "$index" > "$tmp/mirror-replay.tsv"
cmp "$tmp/mirror-replay.tsv" "$dir/mirror-replay.tsv"
