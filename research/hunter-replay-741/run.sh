#!/bin/bash
# From the repository root. K is a directory of Kotlin compiler/runtime jars.
# MODULES is an unpacked Gradle modules-2/files-2.1 cache, or flat jar directory.
set -euo pipefail
export LC_ALL=C
: "${K:?compiler directory missing}" "${MODULES:?dependency directory missing}" "${JAVA_HOME:?JDK 21 required}"
D=research/hunter-replay-741
X=app/src/main/java/com/synthesis/engine/xilon
work=${1:?new working directory required}
mkdir "$work"
mkdir "$work/java"
sha256sum --quiet -c "$D/SOURCES.sha256"
cp="$work/java:$K/kotlin-stdlib.jar:$K/kotlinx-coroutines-core-jvm.jar"
for name in gson-2.11.0.jar okhttp-4.12.0.jar okio-jvm-3.6.0.jar javax.inject-1.jar retrofit-2.11.0.jar json-20240303.jar; do
    jar=$(find "$MODULES" -name "$name" -print -quit)
    test -f "$jar"
    cp="$cp:$jar"
done
java="$JAVA_HOME/bin/java"
compile() {
    "$java" -Xmx2300m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
        -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" "$@"
}
"$java" -version
gcc --version | head -1
sha256sum "$K"/*.jar | sed 's@  .*/@  @' >"$work/toolchain.sha256"
for dep in ${cp//:/ }; do
    if [[ -f "$dep" ]]; then sha256sum "$dep" | sed 's@  .*/@  @' >>"$work/toolchain.sha256"; fi
done
python3 research/native-window-status-standalone-v1/generate-status-copy.py "$work"
gcc -O2 -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    app/src/main/cpp/astropy/bridge.c "$work/bridge-status-v1.c" -o "$work/libastropy_bls.so" -lm
"$JAVA_HOME/bin/javac" -d "$work/java" "$X/WotanBiweight.java"
# Only the unchanged identifier parser from the Android-dependent file is needed.
{ echo 'package com.synthesis.engine.xilon'; grep -A2 '^internal fun vettingTic' "$X/RealVettingEngine.kt"; } >"$work/Tic.kt"
mapfile -t sources < <(awk '$2 ~ /^app.*\.kt$/ && $2 !~ /RealVettingEngine.kt/ {print $2}' "$D/SOURCES.sha256")
compile -d "$work/engine.jar" "${sources[@]}" "$work/Tic.kt"
cp="$cp:$work/engine.jar"
python3 research/marginal-generator-predictive-v1/prepare-marginal.py "$work/Generator.kt"
python3 research/marginal-generator-bootstrap-v1/prepare-bootstrap.py "$work/Bootstrap.kt"
compile -Xfriend-paths="$work/engine.jar" -d "$work/driver.jar" "$D/Replay.kt"
# The two pinned model drivers intentionally share a private class name.
compile -Xfriend-paths="$work/engine.jar" -d "$work/MarginalPredictivePilotKt.jar" "$work/Generator.kt" research/marginal-generator-predictive-v1/MarginalPredictivePilot.kt
compile -Xfriend-paths="$work/engine.jar" -d "$work/BootstrapKt.jar" "$work/Generator.kt" "$work/Bootstrap.kt"
cp="$cp:$work/driver.jar"
abi=$(sha256sum "$work/libastropy_bls.so" | cut -d' ' -f1)
function replay_host() {
    "$java" -Xmx1900m -cp "$cp" com.synthesis.engine.xilon.ReplayKt "$work/libastropy_bls.so" "$abi" "$@"
}
function interrupted_host() {
    local dir=$1
    shift
    local status=0
    replay_host "$dir" interrupt "$@" || status=$?
    test "$status" = 75
    replay_host "$dir" resume "$@"
}
function check_generator() {
    for entry in MarginalPredictivePilotKt BootstrapKt; do
        "$java" -Xmx1300m -cp "$cp:$work/$entry.jar" "com.synthesis.engine.xilon.$entry" . "$work/engine.jar"
    done
}
check_generator >"$work/generator.log" & gen=$!
interrupted_host "$work/resumed" >"$work/restart.log" & restart=$!
replay_host "$work/clean" clean
wait "$restart"
wait "$gen"
python3 "$D/reconstruct.py" "$work/clean" "$work/resumed" >"$work/REPLAY.json"
interrupted_host "$work/follow2" "$work/resumed" >>"$work/restart.log" & restart=$!
replay_host "$work/follow1" clean "$work/clean"
wait "$restart"
python3 "$D/reconstruct.py" "$work/clean" "$work/follow1" "$work/follow2" >"$work/FOLLOW.json"
cat "$work/generator.log" "$work/restart.log"
sha256sum "$work/REPLAY.json" "$work/FOLLOW.json"
