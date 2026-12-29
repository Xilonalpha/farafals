#!/bin/bash
set -euo pipefail
R=hunter-lightkurve-reference
CLASS=hunter-compare/app/build/tmp/kotlin-classes/debug
DEPS=$(find hunter-build/gradle-home/caches/modules-2/files-2.1/{com.google.code.gson/gson/2.11.0,javax.inject,com.squareup.okhttp3/okhttp/4.12.0,com.squareup.retrofit2/retrofit/2.11.0,com.squareup.okio,org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm} -name '*.jar' | paste -sd:)
SDK=compare-out/bin2/kotlinc
mkdir -p "$R/cadences"
JAVA_HOME="$PWD/hunter-build/jdk-21.0.10+7" "$SDK/bin/kotlinc" -jvm-target 17 -cp "$CLASS:$DEPS" -Xfriend-paths="$CLASS" "$R/Replay.kt" -d "$R/replay.jar"
java -cp "$CLASS:$DEPS:$R/replay.jar:$SDK/lib/kotlin-stdlib.jar" com.synthesis.engine.xilon.ReplayKt "$R/all-inputs.tsv" "$R/cadences" > "$R/kotlin.tsv"
