#!/usr/bin/env bash
set -euo pipefail
EVIDENCE="$(cd "$(dirname "$0")"&&pwd)"
REPO="$(realpath "${1:?checkout pinned 38e7a3c source}")"
OUT="$(realpath -m "${2:?fresh scratch output}")"
export KOTLIN_JARS="$(realpath "${3:?Kotlin2.0.21 compiler jars directory}")"
mkdir -p "$OUT"
# don't overwrite existing partial output; copy frozen source, roster and receipts.
cp -n "$EVIDENCE"/{PROTOCOL.md,roster.tsv,bounds.tsv,Engine.kt,HunterErrorSelection.kt,OrbitReplay.kt,run.py,summarize.py} "$OUT/" || true
if [[ -d "$EVIDENCE/batches" ]]; then
  if [[ "${REPLAY_ALL:-false}" == "true" ]]; then
    # Fresh scratch, pin all prior product hashes but re-execute every grid.
    [[ ! -e "$OUT/batches" ]] || { echo "REPLAY_ALL requires a new scratch output" >&2; exit 1; }
    for source in "$EVIDENCE"/batches/*; do
      dest="$OUT/batches/$(basename "$source")"
      mkdir -p "$dest"
      cp "$source/products.tsv" "$dest/"
    done
  else
    cp -rn "$EVIDENCE/batches/" "$OUT/" || true
  fi
fi
cd "$REPO"
sha256sum -c "$EVIDENCE/source-SHA256SUMS.txt"
CP=$(printf '%s:' "$KOTLIN_JARS"/*.jar)
E=app/src/main/java/com/synthesis/engine/xilon
java -Xmx1g -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$CP" -d "$OUT/replay.jar" "$OUT/Engine.kt" "$OUT/OrbitReplay.kt" "$OUT/HunterErrorSelection.kt" "$E"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
python3 "$OUT/run.py" "${4:-0}" "${5:-360}"
python3 "$OUT/summarize.py" "$OUT" > "$OUT/summary.json"
