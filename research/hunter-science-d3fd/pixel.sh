#!/bin/bash
set -euo pipefail
L=research/hunter-science-d3fd
X=app/src/main/java/com/synthesis/engine/xilon
sha256sum -c "$L/pixel.sha256"
if [[ -z "${K:-}" ]];then
    K="$(mktemp -d)"
    while read -r org jar ver;do
        expected=$(awk -v f="$jar.jar" '$2==f{print $1}' "$L/kotlin.sha256")
        test "${#expected}" == 64
        for repo in https://maven-central.storage-download.googleapis.com/maven2 https://repo.maven.apache.org/maven2;do
            if curl --fail --max-time 100 --silent --show-error --proto '=https' -o "$K/$jar.jar" \
                "$repo/org/jetbrains/$org/$jar/$ver/$jar-$ver.jar";then
                wc -c "$K/$jar.jar"
                if echo "$expected  $K/$jar.jar" |sha256sum --status -c -;then break;fi
                echo "REJECTED_MAVEN_BYTES $jar"
            fi
        done
    done <<'LIBS'
kotlin kotlin-compiler-embeddable 2.0.21
kotlin kotlin-stdlib 2.0.21
kotlin kotlin-reflect 1.6.10
kotlin kotlin-script-runtime 2.0.21
kotlinx kotlinx-coroutines-core-jvm 1.8.1
intellij/deps trove4j 1.0.20200330
. annotations 13.0
LIBS
fi
root="$PWD"
(cd "$K" && sha256sum -c "$root/$L/kotlin.sha256")
work="$(mktemp -d)"
{ echo 'package com.synthesis.engine.xilon'
  echo 'import java.nio.*'
  echo 'import kotlin.math.*'
  sed -n '2243,2259p;2295,2354p' "$X/TessFitsLightCurveEngine.kt"
} > "$work/Clock.kt"
java -Xmx1600m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -classpath "$K/kotlin-stdlib.jar" -d "$work/pixel.jar" \
    "$work/Clock.kt" "$X"/{TessPixelAudit,TessApertureContamination,TessPixelCompanion}.kt "$L/FixedPixels.kt"
if [[ "${1:-}" == compile ]];then exit;fi
cd "$work"
for id in tess2018234235059-s0002-0000000388104525-0121-s_tp.fits tess2018292075959-s0004-0000000388104525-0124-s_tp.fits;do
    sector=$(echo "$id" |cut -c23)
    test "$sector" == 2 || test "$sector" == 4
    if curl --fail -L --max-redirs 3 --proto '=https' --proto-redir '=https' --max-filesize 180000000 \
       --max-time 130 --silent --show-error -o "$id" "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F$id";then
        sha256sum "$id"
        java -cp "$K/kotlin-stdlib.jar:$work/pixel.jar" com.synthesis.engine.xilon.FixedPixelsKt "$sector" || echo "PIXEL_READ_FAILED $sector"
    else
        echo "PIXEL_FETCH_FAILED $sector"
    fi
done
