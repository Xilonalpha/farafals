#!/usr/bin/env bash
# Run after :app:compileDebugKotlin. Use Kotlin 2.2.21 and JDK 17+.
set -euo pipefail
out=$(realpath -m "${1:?scratch directory}")
mkdir -p "$out"
base=$(realpath "${2:?directory containing the third cohort FITS}")
testdata=$(realpath "${3:?fourth cohort FITS}")
d=$(dirname "$0")
k=$(realpath app/build/tmp/kotlin-classes/debug)
deps=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
cp="$k:$(find "$deps"/{com.squareup.okhttp3,com.squareup.okio,org.jetbrains.kotlinx,com.squareup.retrofit2,com.google.code.gson,org.json,javax.inject} -name '*.jar' | paste -sd:):${ANDROID_HOME:?}/platforms/android-36/android.jar"
kotlinc -J-Xmx550m -Xfriend-paths="$k" -cp "$cp" -include-runtime -d "$out/check.jar" "$d/AliasReplay.kt" "$d/../individual-noise-20261222/ProductionDiagnosticReplay.kt"
run() { java -Xmx900m -cp "$out/check.jar:$cp" "com.synthesis.engine.xilon.$1" "${@:2}"; }
for group in development holdout; do
  path=$d; dir=$base
  if [[ $group == holdout ]]; then path=$d/holdout; dir=$testdata; fi
  run ProductionDiagnosticReplayKt "$dir" "$path/manifest.tsv" "$out/$group-fit.tsv" > "$out/$group-gates.tsv"
  cmp "$path/run-gates.tsv" "$out/$group-gates.tsv"
  cmp "$path/run-conditional.tsv" "$out/$group-fit.tsv"
  run AliasReplayKt "$dir" "$path/manifest.tsv" "$out/$group-gates.tsv" > "$out/$group-alias.tsv"
  cmp "$path/alias.tsv" "$out/$group-alias.tsv"
done
