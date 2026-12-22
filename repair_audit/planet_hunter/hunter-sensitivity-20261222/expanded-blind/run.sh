#!/bin/bash
set -euo pipefail
# Run from repository root with frozen files copied into WORK and existing Kotlin 2.0.21 jars.
WORK=$(realpath "${1:?working directory containing roster.json and downloaded fits/catalogs}")
JARS=$(realpath "${2:?Kotlin compiler jars plus JSON library}")
HERE=$(dirname "$(realpath "$0")")
sha256sum -c "$HERE/PRODUCTION_SHA256SUMS.txt"
export WORK
python3 -B - <<'PY'
import os,sys,pathlib
sys.path.insert(0,'repair_audit/residual_replay')
from fap_method_pilot import engine_slice
raw=pathlib.Path('app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt').read_text()
i=raw.index('data class SectorCheck');j=raw.index('internal fun isolatedDipEpoch',i) if 'internal fun isolatedDipEpoch' in raw[i:] else len(raw)
out=engine_slice(raw).replace('class Engine {','class TessFitsLightCurveEngine {')+raw[i:j]
pathlib.Path(os.environ['WORK'],'Engine.kt').write_text(out)
PY
cp=$(printf '%s:' "$JARS"/*.jar)
e=app/src/main/java/com/synthesis/engine/xilon
w=app/src/main/java/com/synthesis/service/worker
java -Xmx900m -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$JARS/kotlin-stdlib-2.0.21.jar:$JARS/json-20260719.jar:$JARS/annotations-13.0.jar" -d "$WORK/replay.jar" "$WORK/Engine.kt" "$HERE/ExpandedReplay.kt" "$e"/{TransitShape,PlanetHunterPolicy,HunterResiduals,HunterTceMatch,HunterWindowEvidence,HunterErrorSelection,HunterBlsCheckpoint,HunterFileSpectrum,HunterThirdAlias}.kt "$w"/{HunterDiscoveryCampaign,HunterExoMast,HunterStatus}.kt
# Confirm frozen downloaded bytes before replay (the complete manifest has the original raw HTTP receipts).
python3 - "$WORK" "$HERE/transport.json" <<'PY'
import hashlib,json,pathlib,sys
w=pathlib.Path(sys.argv[1])
for row in json.load(open(sys.argv[2])):
 if row['status']=='RETRIEVED':
  p=w/row['name']
  assert hashlib.sha256(p.read_bytes()).hexdigest()==row['sha256'],row['name']
PY
java -Xmx512m -cp "$WORK/replay.jar:$JARS/kotlin-stdlib-2.0.21.jar:$JARS/json-20260719.jar" com.synthesis.engine.xilon.ExpandedReplayKt "$WORK"
