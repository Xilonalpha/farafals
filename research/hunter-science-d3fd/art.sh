#!/bin/bash
# DEX and two JNI research libraries. No manifest, app build, signing or install.
set -euo pipefail
L=research/hunter-science-d3fd
N=research/hunter-completion-8d86
D=research/hunter-replay-741
source <(sed '/^work=/,$d' "$L/pixel.sh")
sha256sum --quiet -c "$D/SOURCES.sha256"
tail -n +6 "$L/art.sha256"|sha256sum --quiet -c -
work=${1:?new output directory required}
mkdir "$work"
work="$(realpath "$work")"
mkdir "$work/java" "$work/dex" "$work/modules"
if [[ -z "${MODULES:-}" ]];then
    MODULES="$work/modules"
    while read -r org jar ver;do
        f="$jar-$ver.jar"
        expected=$(awk -v f="$f" '$2==f{print $1}' "$L/art.sha256")
        test "${#expected}" == 64
        for repo in https://maven-central.storage-download.googleapis.com/maven2 https://repo.maven.apache.org/maven2;do
            if curl --fail --max-time 100 --silent --show-error --proto '=https' -o "$MODULES/$f" "$repo/$org/$jar/$ver/$f";then
                if echo "$expected  $MODULES/$f" |sha256sum --status -c -;then break;fi
            fi
        done
    done <<'LIBS'
com/google/code/gson gson 2.11.0
com/squareup/okhttp3 okhttp 4.12.0
com/squareup/okio okio-jvm 3.6.0
javax/inject javax.inject 1
com/squareup/retrofit2 retrofit 2.11.0
LIBS
fi
deps=("$K/kotlin-stdlib.jar" "$K/kotlinx-coroutines-core-jvm.jar")
while read -r hash file;do
    path=$(find "$MODULES" -name "$file" -print -quit)
    echo "$hash  $path"|sha256sum -c -
    deps+=("$path")
done < <(head -5 "$L/art.sha256")
lib="$ANDROID_HOME/platforms/android-36/android.jar"
d8="$ANDROID_HOME/build-tools/35.0.0/d8"
cp=$(IFS=:;echo "${deps[*]}")
javac --release 17 -d "$work/java" "$X/WotanBiweight.java"
jar cf "$work/wotan.jar" -C "$work/java" .
{ echo 'package com.synthesis.engine.xilon'; grep -A2 '^internal fun vettingTic' "$X/RealVettingEngine.kt"; } >"$work/Tic.kt"
{ sed '/^private const val P=/,$d' "$N/Pairs.kt"; cat "$L/ArchiveArt.kt"; } > "$work/ArchiveArt.kt"
mapfile -t sources < <(awk '$2 ~ /^app.*\.kt$/ && $2 !~ /RealVettingEngine.kt/ {print $2}' "$D/SOURCES.sha256")
java -Xmx2900m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -classpath "$work/java:$cp:$lib" -d "$work/engine.jar" \
    "${sources[@]}" "$work/Tic.kt" "$D/Edge.kt" "$work/ArchiveArt.kt"
"$d8" --min-api 30 --lib "$lib" --output "$work/dex/code.zip" "$work/engine.jar" "$work/wotan.jar" "${deps[@]}"
unzip -l "$work/dex/code.zip" | head -15
python3 research/native-window-status-standalone-v1/generate-status-copy.py "$work"
if [[ "${2:-}" == compile-only ]];then exit 0;fi
cc="${ANDROID_NDK_HOME:?}/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android30-clang"
"$cc" -O2 -ffp-contract=off -fPIC -shared app/src/main/cpp/astropy/bridge.c "$work/bridge-status-v1.c" -lm -o "$work/dex/vendor.so"
"$cc" -O2 -ffp-contract=off -fPIC -shared "$D/circular.c" -lm -o "$work/dex/circular.so"
bash "$L/emulate.sh" "$work"
