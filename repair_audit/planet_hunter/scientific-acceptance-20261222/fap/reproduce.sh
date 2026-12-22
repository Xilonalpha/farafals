#!/usr/bin/env bash
# Exact source checkout is required; run from any directory.
set -euo pipefail
D="$(cd "$(dirname "$0")"&&pwd)"
REPO="$(realpath "${1:?exact 2a3dc7a checkout}")"
OUT="$(realpath -m "${2:?fresh scratch output}")"
KOTLIN_LIB="${3:?Gradle 8.11.1 lib directory}"
mkdir -p "$OUT"/{evidence,indices,fits}
cp "$D"/{roster.tsv,products.tsv} "$OUT/evidence/"
cd "$REPO"
test "$(git rev-parse HEAD)" = 2a3dc7a6d132ed5172e9e1d45d9687f542f160bd
sha256sum -c "$D/source-SHA256SUMS.txt"
# Check roster freeze against the original published metadata. Any archive revision fails, not substitutes.
python3 "$D/freeze_roster.py" "$REPO" "$OUT" >"$OUT/evidence/roster-freeze.log"
cmp "$D/roster.tsv" "$OUT/evidence/roster.tsv"
python3 "$D/fetch.py" "$OUT"
export OUT
python3 - <<'PY'
import os,runpy
from pathlib import Path
s=Path('app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt').read_text()
m=runpy.run_path('repair_audit/residual_replay/fap_method_pilot.py')
out=m['engine_slice'](s)+s[s.index('data class SectorCheck'):s.index('internal fun isolatedDipEpoch')]
Path(os.environ['OUT'],'Engine.kt').write_text(out)
PY
E=app/src/main/java/com/synthesis/engine/xilon
java -Xmx1g -cp "$KOTLIN_LIB/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$KOTLIN_LIB/kotlin-stdlib-2.0.20.jar" -d "$OUT/replay.jar" "$OUT/Engine.kt" "$D/OrbitMaxReplay.kt" "$E"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
java -Xmx1g -cp "$OUT/replay.jar:$KOTLIN_LIB/kotlin-stdlib-2.0.20.jar" com.synthesis.engine.xilon.OrbitMaxReplayKt "$OUT/evidence/products.tsv" "$OUT/fits" >"$OUT/evidence/results.tsv" 2>"$OUT/evidence/unresolved.log"
python3 "$D/summarize.py" "$OUT/evidence" >"$OUT/evidence/summary.json"
python3 "$D/acceptance_bound.py" "$REPO" >"$OUT/evidence/acceptance-bound.json"
python3 repair_audit/residual_replay/fap_marginal_gate.py -q
