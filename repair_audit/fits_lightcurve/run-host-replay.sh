#!/usr/bin/env bash
# Requires a Kotlin 2.x CLI, Java 17+, curl, and Gson/OkHttp/Okio/Retrofit/
# javax.inject/JUnit/Hamcrest/coroutines jars in SINTESYS_FITS_CLASSPATH.
set -euo pipefail
out=$(realpath "${1:?pass an external scratch output directory}")
repo=$(cd -- "$(dirname -- "$0")/../.." && pwd)
cd "$repo"
src=app/src/main/java/com/synthesis
mkdir -p "$out"
tess='https://mast.stsci.edu/api/v0.1/Download/file/?uri=mast:TESS/product/'
hlsp='https://mast.stsci.edu/api/v0.1/Download/file/?uri=mast:HLSP/qlp/'
download() {
    if [[ ! -s "$out/$1" ]]; then
        curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
            --retry 2 --max-time 120 --output "$out/$1.part" "$2"
        mv "$out/$1.part" "$out/$1"
    fi
}
download s27-fast-lc.fits "${tess}tess2020186164531-s0027-0000000261136679-0189-a_fast-lc.fits"
download s46-lc.fits "${tess}tess2021336043614-s0046-0000000110996418-0217-s_lc.fits"
download s46-dvt.fits "${tess}tess2021337012456-s0046-s0046-0000000110996418-00547_dvt.fits"
download qlp-s46.fits "${hlsp}s0046/0000/0001/1099/6418/hlsp_qlp_tess_ffi_s0046-0000000110996418_tess_v01_llc.fits"
download qlp-s94.fits "${hlsp}s0094/0000/0000/0221/1313/hlsp_qlp_tess_ffi_s0094-0000000002211313_tess_v01_llc.fits"
# This production helper resides in an Android/Room transitive compilation
# unit; extract its exact body for this JVM boundary (not a mock or replacement).
{ printf 'package com.synthesis.engine.xilon\n'; sed -n '/^internal fun vettingTic(/,/^$/p' "$src/engine/xilon/RealVettingEngine.kt"; } > "$out/VettingTic.kt"
grep -q '^internal fun vettingTic' "$out/VettingTic.kt"
cp=${SINTESYS_FITS_CLASSPATH:?provide dependency jars on the full host classpath}
"${KOTLINC:-kotlinc}" -jvm-target 17 -cp "$cp" -include-runtime -d "$out/verify-fits.jar" \
    "$src"/engine/xilon/{TessFitsLightCurveEngine,MastPagedRows,TessPixelCompanion,TessPixelAudit,TessProductIndex,TessArchivePhotometry,TransitShape,HunterSectorPlanner,PlanetHunterPolicy}.kt \
    "$src"/engine/astrometry/AstrometryEngine.kt \
    "$src"/data/remote/api/MastPortalAndGaiaApis.kt \
    "$src"/domain/model/xilon/XilonModels.kt "$src"/domain/model/exoplanet/{PhotometricModels,StellarTemplateModels,PointLensMagnification}.kt \
    "$out/VettingTic.kt" \
    app/src/test/java/com/synthesis/engine/xilon/TessFitsProvenanceTest.kt \
    app/src/test/java/com/synthesis/{Tess101Test,MastRecovery121Test,MastFallback120Test,MastFitsTransportCancellationTest,MastDiskLightCurveTest}.kt \
    app/src/test/java/com/synthesis/engine/xilon/{MastPagedRowsTest,NativeTessMedianTest}.kt \
    repair_audit/fits_lightcurve/FitsLightCurveLiveReplay.kt
measure() {
    python3 -B - "$@" <<'MEASURE'
import resource
import subprocess
import sys
import time
started = time.perf_counter()
subprocess.run(sys.argv[1:], check=True)
r = resource.getrusage(resource.RUSAGE_CHILDREN)
print(f"host_elapsed_s={time.perf_counter()-started:.3f} user_cpu_s={r.ru_utime:.3f} "
      f"sys_cpu_s={r.ru_stime:.3f} peak_rss_kib={r.ru_maxrss}")
MEASURE
}
measure java -cp "$out/verify-fits.jar:$cp" com.synthesis.engine.xilon.FitsLightCurveLiveReplayKt "$out"
measure java -cp "$out/verify-fits.jar:$cp:app/src/main/resources" org.junit.runner.JUnitCore \
    com.synthesis.engine.xilon.TessFitsProvenanceTest com.synthesis.Tess101Test \
    com.synthesis.MastRecovery121Test com.synthesis.MastFallback120Test com.synthesis.MastFitsTransportCancellationTest com.synthesis.MastDiskLightCurveTest \
    com.synthesis.engine.xilon.MastPagedRowsTest com.synthesis.engine.xilon.NativeTessMedianTest
