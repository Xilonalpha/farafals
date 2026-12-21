#!/usr/bin/env bash
# Real MAST TPF bytes through the application's exact resolver/reader in a
# fixture HTTP transport. This is a host JVM test, not Android or live network.
set -euo pipefail
product=$(realpath "${1:?pass the real WASP-126 S98 TPF}")
out=$(realpath -m "${2:?pass a scratch directory}")
repo=$(cd -- "$(dirname -- "$0")/../../.." && pwd)
cd "$repo"
mkdir -p "$out"
printf 'f19c373a45aad53729cc309aa9c7cce1133e10debe7bc73984abde590ee45d95  %s\n' "$product" | sha256sum -c
ln -sfn "$product" "$out/tp.fits"
src=app/src/main/java/com/synthesis
{ printf 'package com.synthesis.engine.xilon\n'; sed -n '/^internal fun vettingTic(/,/^$/p' "$src/engine/xilon/RealVettingEngine.kt"; } > "$out/VettingTic.kt"
# Copy this single existing test method, including the shared imports exactly.
sed '/^class Wasp126Test/,$d' repair_audit/wasp126/Wasp126Test.kt > "$out/Wasp126Test.kt"
printf 'class Wasp126Test {\n' >> "$out/Wasp126Test.kt"
sed -n '/    @Test fun autonomousPixelEntryKeepsIdentityAndFullDigest/,$p' repair_audit/wasp126/Wasp126Test.kt >> "$out/Wasp126Test.kt"
cp=${SINTESYS_FITS_CLASSPATH:?provide Gson, OkHttp, Okio, Retrofit, javax.inject, JUnit, Hamcrest and coroutines jars}
"${KOTLINC:-kotlinc}" -jvm-target 17 -cp "$cp" -include-runtime -d "$out/run.jar" \
    "$src"/engine/xilon/{TessFitsLightCurveEngine,MastPagedRows,TessPixelCompanion,TessPixelAudit,TessProductIndex,TessArchivePhotometry,TransitShape,HunterSectorPlanner,PlanetHunterPolicy}.kt \
    "$src"/engine/astrometry/AstrometryEngine.kt \
    "$src"/data/remote/api/MastPortalAndGaiaApis.kt \
    "$src"/domain/model/xilon/XilonModels.kt "$src"/domain/model/exoplanet/{PhotometricModels,StellarTemplateModels,PointLensMagnification}.kt \
    "$out/VettingTic.kt" "$out/Wasp126Test.kt"
GITHUB_WORKSPACE="$out" java -Xmx800m -cp "$out/run.jar:$cp" org.junit.runner.JUnitCore com.synthesis.engine.xilon.Wasp126Test
