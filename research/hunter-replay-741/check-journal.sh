#!/bin/bash
# From repository root after run.sh. Each native binding receives a fresh JVM.
set -euo pipefail
D=research/hunter-replay-741
test_src=app/src/test/java/com/synthesis/service/worker/HunterAlternativeCheckpointTest.kt
work=${1:?output directory of run.sh}
test -f "$work/engine.jar"
tmp=$(mktemp -d "$work"/journal.XXXXXX)
cp="$work/java:$K/kotlin-stdlib.jar:$K/kotlinx-coroutines-core-jvm.jar:$work/engine.jar"
for name in gson-2.11.0.jar okhttp-4.12.0.jar okio-jvm-3.6.0.jar javax.inject-1.jar retrofit-2.11.0.jar json-20240303.jar junit-4.13.2.jar hamcrest-core-1.3.jar; do
    jar=$(find "$MODULES" -name "$name" -print -quit)
    test -f "$jar"
    cp="$cp:$jar"
done
java="$JAVA_HOME/bin/java"
"$java" -Xmx1500m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" -Xfriend-paths="$work/engine.jar" \
    -d "$tmp/tests.jar" "$test_src" "$D/Journal.kt" "$D/Terminal.kt"
cp="$tmp/tests.jar:$cp:$tmp"
cat >"$tmp/Single.java" <<'JAVA'
import org.junit.runner.*;
class Single {
    public static void main(String[] args) throws Exception {
        Class<?> c = Class.forName("com.synthesis.service.worker.HunterAlternativeCheckpointTest");
        Result r = new JUnitCore().run(Request.method(c,args[0]));
        if (r.getRunCount()!=1 || r.getIgnoreCount()!=0 || !r.wasSuccessful()) {
            for (var f:r.getFailures()) System.err.println(f.getTrace());
            throw new IllegalStateException(args[0]);
        }
        System.out.println("PASS "+args[0]);
    }
}
JAVA
"$JAVA_HOME/bin/javac" -cp "$cp" -d "$tmp" "$tmp/Single.java"
lib=$(realpath "$work/libastropy_bls.so")
abi=$(sha256sum "$lib" | cut -d' ' -f1)
mapfile -t methods < <(sed -nE 's/^ +@Test fun ([A-Za-z0-9_]+)\(.*/\1/p' "$test_src")
test "${#methods[@]}" -eq 14
for method in "${methods[@]}"; do
    "$java" -cp "$cp" -Djava.library.path="$(dirname "$lib")" -Dsintesys.research.boundAbiPath="$lib" \
        -Dsintesys.research.boundAbiSha256="$abi" -Dsintesys.research.nativeStatusMode=status-v1 Single "$method"
done
"$java" -cp "$cp" experimental.hunter.replay.TerminalKt
function test_journal() {
    "$java" -cp "$cp" com.synthesis.service.worker.JournalKt "$lib" "$abi" "$tmp/$1" "$2"
}
test_journal clean clean
test_journal sliced pause
test_journal sliced resume
diff -qr "$tmp/clean" "$tmp/sliced"
status=0
test_journal interrupted crash || status=$?
test "$status" = 76
test -z "$(find "$tmp/interrupted" -name '*-B.json' -o -name '*-native-pair-v1')"
test_journal interrupted clean
# The interrupted staging folder is retained but ignored. Only the published pair counts.
diff -qr -x '.pending-*' "$tmp/clean" "$tmp/interrupted"
for name in 0-A.json 0-research-a.json; do
    cp -R "$tmp/sliced" "$tmp/corrupt-$name"
    file=$(find "$tmp/corrupt-$name" -name "$name")
    printf 'damaged' >"$file"
    test_journal "corrupt-$name" damaged
    test "$(cat "$file")" = damaged
done
echo 'JOURNAL_OK'
