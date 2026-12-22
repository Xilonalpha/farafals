#!/bin/bash
set -euo pipefail
# Repository absolute path and Gradle distribution lib directory (Kotlin 2.0.20)
repo="$(realpath "${1:?frozen repository}")"
G="$(realpath "${2:?gradle-8.11.1/lib}")"
SRC="$repo/app/src/main/java/com/synthesis/engine/xilon"
test "$(git -C "$repo" rev-parse HEAD)" = "2a3dc7a6d132ed5172e9e1d45d9687f542f160bd"
sha256sum -c frozen-tpf.sha256
python - "$SRC" <<'PY'
from pathlib import Path
import sys
src=(Path(sys.argv[1])/'TessFitsLightCurveEngine.kt').read_text()
a=src[src.index('internal fun validFitsChecksum(bytes:'):src.index('// Some SPOC products split')]
b=src[src.index('internal data class TessClock'):src.index('internal fun tessLightCurveColumnClock')]
Path('SharedFits.kt').write_text('package com.synthesis.engine.xilon\nimport java.nio.ByteBuffer\nimport java.nio.ByteOrder\n'+a+b)
PY
java -XX:-UsePerfData -cp "$G/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$G/kotlin-stdlib-2.0.20.jar" -d tpf-replay.jar "$SRC/TessPixelAudit.kt" "$SRC/TessApertureContamination.kt" SharedFits.kt Replay.kt
java -XX:-UsePerfData -cp "tpf-replay.jar:$G/kotlin-stdlib-2.0.20.jar" com.synthesis.engine.xilon.ReplayKt frozen-tpf.tsv tpf > reproduced.tsv
cmp reproduced.tsv tpf-results.tsv
