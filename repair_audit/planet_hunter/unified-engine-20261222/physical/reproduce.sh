#!/bin/bash
set -euo pipefail
repo="$(realpath "${1:?repository with patch applied}")"
tools="$(realpath "${2:?tools directory with gradle-8.11.1 and junit.jar/hamcrest.jar}")"
G="$tools/gradle-8.11.1/lib"
W="$repo/app/src/main/java/com/synthesis/service/worker"
E="$repo/app/src/main/java/com/synthesis/engine/xilon"
T="$repo/app/src/test/java/com/synthesis"
# Re-extract only pure functions from Android-dependent source to execute on a host JVM.
python - "$W" "$E" <<'PY'
from pathlib import Path
import sys
w,e=map(Path,sys.argv[1:])
src=(w/'HunterAutonomousVetting.kt').read_text()
a=src[src.index('internal data class HunterVettingProduct'):src.index('/** Review evidence only;')]
b=src[src.index('internal fun hunterVettingIdentity'):src.index('internal fun hunterPixelReceipt')]
c=src[src.index('internal fun hunterOccultationReviewIdentity'):]
transport=(w/'HunterResumableTransport.kt').read_text()
start=transport.index('internal fun sha(bytes: ByteArray)')
sha=transport[start:transport.index('\n\n',start)]
Path('IdentityExtract.kt').write_text('package com.synthesis.service.worker\nimport com.synthesis.engine.xilon.HunterEphemeris\nimport com.synthesis.engine.xilon.HunterProduct\nimport java.security.MessageDigest\n'+a+b+c+'\ninternal object HunterResumableTransport {\n'+sha+'\n}\n')
src=(e/'TessFitsLightCurveEngine.kt').read_text()
a=src[src.index('internal fun validFitsChecksum(bytes:'):src.index('// Some SPOC products split')]
b=src[src.index('internal data class TessClock'):src.index('internal fun tessLightCurveColumnClock')]
Path('SharedFits.kt').write_text('package com.synthesis.engine.xilon\nimport java.nio.ByteBuffer\nimport java.nio.ByteOrder\n'+a+b)
PY
compiler=(java -XX:-UsePerfData -cp "$G/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect)
"${compiler[@]}" -classpath "$G/kotlin-stdlib-2.0.20.jar:$tools/junit.jar" -d review-tests.jar "$W/HunterStatus.kt" "$W/HunterEclipseReviewScope.kt" "$E/HunterTceMatch.kt" "$E/PlanetHunterPolicy.kt" IdentityExtract.kt "$T/HunterEclipseReviewScopeTest.kt" "$T/HunterOccultationResumeIdentityTest.kt"
java -XX:-UsePerfData -cp "review-tests.jar:$G/kotlin-stdlib-2.0.20.jar:$tools/junit.jar:$tools/hamcrest.jar" org.junit.runner.JUnitCore com.synthesis.HunterEclipseReviewScopeTest com.synthesis.HunterOccultationResumeIdentityTest
"${compiler[@]}" -classpath "$G/kotlin-stdlib-2.0.20.jar" -d review-replay.jar "$W/HunterStatus.kt" "$W/HunterEclipseReviewScope.kt" "$E/PlanetHunterPolicy.kt" Replay.kt
A="$repo/repair_audit/planet_hunter/secondary-physics-20261222"
java -XX:-UsePerfData -cp "review-replay.jar:$G/kotlin-stdlib-2.0.20.jar" com.synthesis.service.worker.ReplayKt "$A/cohort/selection.tsv" "$A/production-secondary.tsv" "$A/production-regression.tsv" > route-reproduced.tsv
cmp route-reproduced.tsv historical-route.tsv
sha256sum -c frozen-tpf.sha256
"${compiler[@]}" -classpath "$G/kotlin-stdlib-2.0.20.jar" -d tpf-replay.jar "$E/TessPixelAudit.kt" "$E/TessApertureContamination.kt" SharedFits.kt PixelReplay.kt
java -XX:-UsePerfData -cp "tpf-replay.jar:$G/kotlin-stdlib-2.0.20.jar" com.synthesis.engine.xilon.PixelReplayKt frozen-tpf.tsv tpf > reproduced.tsv 2> reproduced-errors.log
if grep -q 'internal class PixelLayout' "$E/TessPixelAudit.kt"; then
  cmp rectangular-results.tsv reproduced.tsv
  "${compiler[@]}" -classpath "$G/kotlin-stdlib-2.0.20.jar:$tools/junit.jar" -d rectangular-test.jar "$E/TessPixelAudit.kt" "$E/TessApertureContamination.kt" SharedFits.kt "$T/TessRectangularPixelTest.kt" "$T/TessPixelControlTest.kt"
  java -XX:-UsePerfData -cp "rectangular-test.jar:$G/kotlin-stdlib-2.0.20.jar:$tools/junit.jar:$tools/hamcrest.jar" org.junit.runner.JUnitCore com.synthesis.TessRectangularPixelTest com.synthesis.TessPixelControlTest
  python rectangular-oracle.py
else
  cmp tpf-results.tsv reproduced.tsv
fi
