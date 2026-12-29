#!/usr/bin/env bash
# Host JVM/JNI reproduction of the worker's shared native trial route; not Android certification.
# Usage (from repo root): bash path/to/replay.sh GRADLE_8_11_1_LIB FITS_DIRECTORY JDK_INCLUDE JSON_JUNIT_HAMCREST_CLASSPATH
set -euo pipefail
lib=$(realpath "$1"); data=$(realpath "$2"); jni=$(realpath "$3"); extra=$4
dir=$(cd "$(dirname "$0")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
(cd .; sha256sum -c "$dir/engine-source-sha256.txt")
python3 - "$tmp" <<'PY'
import importlib.util,pathlib,sys
p='repair_audit/planet_hunter/replay-unpromoted.py'
s=importlib.util.spec_from_file_location('extract',p);m=importlib.util.module_from_spec(s);s.loader.exec_module(m)
out=pathlib.Path(sys.argv[1]);(out/'Engine.kt').write_text(m.source())
p=pathlib.Path('app/src/main/java/com/synthesis/service/worker/HunterResumableTransport.kt')
s=p.read_text();i=s.index('        internal fun sha(bytes: ByteArray)');j=s.index('\n\n',i)
(out/'TransportDigest.kt').write_text('package com.synthesis.service.worker\nimport java.security.MessageDigest\ninternal object HunterResumableTransport {\n'+s[i:j]+'\n}\n')
PY
gcc -O2 -ffp-contract=off -fPIC -shared -I"$jni" -I"$jni/linux" app/src/main/cpp/astropy/bridge.c -lm -o "$tmp/libastropy_bls.so"
cp="$lib/kotlin-stdlib-2.0.20.jar:$extra"
src=app/src/main/java/com/synthesis/engine/xilon
worker=app/src/main/java/com/synthesis/service/worker
java -Xmx1g -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$cp" -d "$tmp/test.jar" "$tmp/Engine.kt" "$tmp/TransportDigest.kt" "$dir/NativeUnifiedReplay.kt" "$src"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape,AstropyBls}.kt "$worker/HunterAlternativeCheckpoint.kt" app/src/androidTest/java/com/synthesis/AstropyBackendTest.kt app/src/test/java/com/synthesis/service/worker/HunterAlternativeCheckpointTest.kt
java -Djava.library.path="$tmp" -cp "$tmp/test.jar:$cp" org.junit.runner.JUnitCore com.synthesis.engine.xilon.AstropyBackendTest com.synthesis.service.worker.HunterAlternativeCheckpointTest
java -Djava.library.path="$tmp" -Xmx900m -cp "$tmp/test.jar:$cp" com.synthesis.engine.xilon.NativeUnifiedReplayKt "$data" "$dir/manifest.tsv" > "$tmp/replay.tsv"
cmp "$tmp/replay.tsv" "$dir/replay.tsv"
echo 'Verified exact receipt replay'
