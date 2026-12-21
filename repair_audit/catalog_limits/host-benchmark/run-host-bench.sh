#!/usr/bin/env bash
# The prior app JVM test build must exist. This compiles only the stress harness.
set -euo pipefail
export LC_ALL=C
setup=${1:?Usage: run-host-bench.sh TEST_BUILD_DIR ROWS...}
shift
test "$#" -gt 0
setup=$(realpath "$setup")
self=$(realpath "$(dirname "$0")")
build="$setup/repo/app/build"
cache="$setup/gradle-home/caches/modules-2/files-2.1"
java="$setup/jdk/bin/java"
junitarg=$(find "$setup/gradle-home/.tmp" -maxdepth 1 -name 'gradle-worker-classpath*' -exec grep -l '/bundleDebugClassesToRuntimeJar/classes.jar' '{}' + | head -1)
cp=$(sed -n '2p' "$junitarg")
app="$build/intermediates/runtime_app_classes_jar/debug/bundleDebugClassesToRuntimeJar/classes.jar"
test -f "$app"
sdk="$setup/robo-sdk/android-all-instrumented-16-robolectric-13921718-i7.jar"
test -f "$sdk"
compiler=$(find "$cache" \( -name 'kotlin-compiler-embeddable-2.0.21.jar' -o -name 'trove4j-*.jar' -o -name 'kotlin-stdlib-2.0.21.jar' -o -name 'kotlin-script-runtime-2.0.21.jar' -o -name 'kotlin-daemon-embeddable-2.0.21.jar' -o -name 'annotations-13.0.jar' -o -name 'kotlinx-coroutines-core-jvm-1.6.4.jar' \) -print | paste -sd:)
mkdir -p "$self/out"
"$java" -Xmx512m -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -jvm-target 17 -Xfriend-paths="$app" \
  -cp "$cp:$setup/sdk/platforms/android-36/android.jar" \
  -d "$self/out/bench.jar" "$self/PureTicHostBenchmark.kt"
export JAVA_HOME="$setup/jdk"
cd "$setup/repo/app"
for n in "$@"; do
  timeout 240 "$java" -Xms128m -Xmx1024m -XX:ActiveProcessorCount=2 \
    -Drobolectric.offline=true -Drobolectric.dependency.dir="$setup/robo-sdk" -Dsintesys.bench.rows="$n" \
    -cp "$self/out/bench.jar:$cp" org.junit.runner.JUnitCore com.synthesis.PureTicHostBenchmark \
    2>&1 | tee "$self/out/rows-$n.log"
done
