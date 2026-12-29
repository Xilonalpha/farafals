#!/bin/bash
source research/hunter-completion-8d86/jvm.sh
t="$out/android"
suffix=""
if [[ "${REFERENCE:-0}" == 1 ]]; then suffix="-single"; fi
cp="$(cat "$t/runtime"):$t/runner.jar:$ANDROID_HOME/platforms/android-36/android.jar"
if [[ "${REUSE_TEST_CLASS:-0}" != 1 ]]; then
    "$java" -Xmx1400m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
        -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" -Xfriend-paths="$work/engine.jar,$t/runner.jar" \
        -d "$t/test.jar" "$N/AndroidPair.kt"
fi
"$java" -Xmx2600m -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO" \
    -Dpair.reference="${REFERENCE:-0}" -Dpair.out="$t/$3$suffix" -Dpair.tic="$3" -Dpair.lib="$work/libastropy_bls.so" \
    -cp "$t/test.jar:$cp" org.junit.runner.JUnitCore com.synthesis.service.worker.AndroidPair
