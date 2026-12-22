#!/usr/bin/env bash
# From a working directory containing the FITS paths listed in the manifests.
# Usage: SINTESYS_CLASSES=... REPLAY_CP=... KOTLIN_HOME=... bash run-engine-reference.sh SOURCE.kt ARG...
set -euo pipefail
: "${KOTLIN_HOME:?set to compatible Kotlin compiler installation}"
: "${SINTESYS_CLASSES:?compileDebugKotlin output directory}"
: "${REPLAY_CP:?colon-separated Gradle Gson/Retrofit/OkHttp/Okio/Coroutines/javax.inject jars}"
SOURCE="$1"; shift
CLASS="$(basename "$SOURCE" .kt)Kt"
JAR=$(mktemp --suffix=.jar)
trap 'rm -f "$JAR"' EXIT
"$KOTLIN_HOME/bin/kotlinc" -jvm-target 17 -cp "$SINTESYS_CLASSES:$REPLAY_CP" -Xfriend-paths="$SINTESYS_CLASSES" "$SOURCE" -d "$JAR"
java -Xmx1g -cp "$SINTESYS_CLASSES:$REPLAY_CP:$JAR:$KOTLIN_HOME/lib/kotlin-stdlib.jar" "com.synthesis.engine.xilon.$CLASS" "$@"
