#!/usr/bin/env bash
# After :app:compileDebugKotlin, with JAVA_HOME, ANDROID_HOME and Kotlin 2.2.21.
set -euo pipefail
out=$(realpath -m "${1:?scratch folder}")
mkdir -p "$out"
d=$(dirname "$0")
k=$(realpath app/build/tmp/kotlin-classes/debug)
deps=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
cp="$k:$(find "$deps"/{com.squareup.okhttp3,com.squareup.okio,org.jetbrains.kotlinx,com.squareup.retrofit2,com.google.code.gson,org.json,javax.inject} -name '*.jar' | paste -sd:):${ANDROID_HOME:?}/platforms/android-36/android.jar"
gcc -O2 -ffp-contract=off -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" app/src/main/cpp/astropy/bridge.c -lm -o "$out/libastropy_bls.so"
kotlinc -J-Xmx550m -Xfriend-paths="$k" -cp "$cp" -include-runtime -d "$out/check.jar" "$d/NativeReplay.kt"
for cohort in fresh fourth; do
  dir=$2; pair=$d/../third-paired
  if [[ $cohort == fourth ]]; then dir=$3; pair=$pair/holdout; fi
  java -Djava.library.path="$out" -Xmx750m -cp "$out/check.jar:$cp" com.synthesis.engine.xilon.NativeReplayKt "$dir" "$pair/manifest.tsv" "$out" > "$out/$cohort.txt"
done
python3 "$d/compare.py" "$out"
