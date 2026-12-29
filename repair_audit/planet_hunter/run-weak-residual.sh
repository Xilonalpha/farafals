#!/usr/bin/env bash
set -eu
h=repair_audit/planet_hunter
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
python3 -B -c "import runpy; print(runpy.run_path('$h/replay-unpromoted.py')['source']())" > "$out/Engine.kt"
kotlinc -include-runtime -d "$out/weak.jar" "$out/Engine.kt" "$h/WeakResidualPanel.kt" app/src/main/java/com/synthesis/engine/xilon/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
java -Xmx600m -jar "$out/weak.jar" "$1" "$h/kotlin-coherent-control-products.tsv"
