#!/usr/bin/env bash
# :app:compileDebugKotlin completed, requires JDK, Kotlin 2.2.21, GCC, Astropy 8.0.3.
set -euo pipefail
out=$(realpath -m "${1:?scratch folder}")
data=$(realpath "${2:?FITS directory}")
manifest=$(realpath "${3:?manifest}")
mkdir -p "$out"
d=$(dirname "$0")
k=$(realpath app/build/tmp/kotlin-classes/debug)
deps=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
cp="$k:$(find "$deps"/{com.squareup.okhttp3,com.squareup.okio,org.jetbrains.kotlinx,com.squareup.retrofit2,com.google.code.gson,org.json,javax.inject} -name '*.jar' | paste -sd:):${ANDROID_HOME:?}/platforms/android-36/android.jar"
gcc -O2 -ffp-contract=off -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" app/src/main/cpp/astropy/bridge.c -lm -o "$out/libastropy_bls.so"
"${KOTLINC:-kotlinc}" -J-Xmx550m -Xfriend-paths="$k" -cp "$cp" -include-runtime -d "$out/check.jar" "$d/ProductionGridReplay.kt"
java -XX:-UsePerfData -Djava.library.path="$out" -Xmx750m -cp "$out/check.jar:$cp" com.synthesis.engine.xilon.ProductionGridReplayKt "$data" "$manifest" "$out" > "$out/kotlin.tsv"
PYTHONPATH="${PYTHONPATH:-}" python3 "$d/full_grid.py" "$out" > "$out/preflight.log"
java -XX:-UsePerfData -Djava.library.path="$out" -Xmx750m -cp "$out/check.jar:$cp" com.synthesis.engine.xilon.ProductionGridReplayKt "$data" "$manifest" "$out" "$out/nominees.tsv" > "$out/heldout-alias.tsv"
