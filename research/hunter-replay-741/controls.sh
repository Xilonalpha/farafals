#!/bin/bash
set -euo pipefail
D=research/hunter-replay-741
work=${1:?output directory of run.sh}
cp="$work/java:$K/kotlin-stdlib.jar:$K/kotlinx-coroutines-core-jvm.jar:$work/engine.jar"
for name in gson-2.11.0.jar okhttp-4.12.0.jar okio-jvm-3.6.0.jar javax.inject-1.jar retrofit-2.11.0.jar json-20240303.jar; do
    jar=$(find "$MODULES" -name "$name" -print -quit)
    test -f "$jar"
    cp="$cp:$jar"
done
"$JAVA_HOME/bin/java" -Xmx1500m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" -Xfriend-paths="$work/engine.jar" \
    -d "$work/controls.jar" "$D/Controls.kt"
"$JAVA_HOME/bin/java" -cp "$cp:$work/controls.jar" com.synthesis.engine.xilon.ControlsKt "$work/clean"
