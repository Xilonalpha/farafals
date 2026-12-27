#!/bin/bash
# Called from the project root after run.sh using the same build inputs.
set -euo pipefail
D=research/hunter-replay-741
work=${1:?output directory of run.sh}
cp="$work/java:$K/kotlin-stdlib.jar:$K/kotlinx-coroutines-core-jvm.jar:$work/engine.jar"
for name in gson-2.11.0.jar okhttp-4.12.0.jar okio-jvm-3.6.0.jar javax.inject-1.jar retrofit-2.11.0.jar json-20240303.jar; do
    jar=$(find "$MODULES" -name "$name" -print -quit)
    test -f "$jar"
    cp="$cp:$jar"
done
gcc -std=c11 -O2 -ffp-contract=off -Wall -Wextra -Werror -fPIC -shared \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" "$D/circular.c" -lm -o "$work/circular.so"
"$JAVA_HOME/bin/java" -Xmx1500m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" -Xfriend-paths="$work/engine.jar" \
    -d "$work/edge.jar" "$D/Edge.kt"
vendor="$work/libastropy_bls.so"
lib="$work/circular.so"
"$JAVA_HOME/bin/java" -Xmx1500m -cp "$cp:$work/edge.jar" com.synthesis.engine.xilon.EdgeKt \
    "$vendor" "$(sha256sum "$vendor" | cut -d' ' -f1)" "$lib" "$(sha256sum "$lib" | cut -d' ' -f1)" >"$work/edge-raw.json"
python3 "$D/edge.py" "$work" >"$work/EDGE.json"
