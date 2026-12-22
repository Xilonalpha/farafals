#!/usr/bin/env bash
# usage: bash reproduce.sh <exact-repo> <Kotlin-compiler-gradle-lib-dir> <prior-pinned-FITS-dir>
set -euo pipefail
repo=$(realpath "$1"); lib=$(realpath "$2"); data=$(realpath "$3"); dir=$(cd "$(dirname "$0")" && pwd)
[[ $(git -C "$repo" rev-parse HEAD) == 41b97ea8611f9de1e632e61d0cf6e8ef1616deba ]]
(cd "$repo"; sha256sum -c "$dir/source-sha256.txt")
cd "$repo"
python3 - "$dir" <<'PY'
import importlib.util,sys,pathlib
p='repair_audit/planet_hunter/replay-unpromoted.py'
s=importlib.util.spec_from_file_location('extract',p);m=importlib.util.module_from_spec(s);s.loader.exec_module(m)
(pathlib.Path(sys.argv[1])/'Engine.kt').write_text(m.source())
PY
src="$repo/app/src/main/java/com/synthesis/engine/xilon"
java -Xmx1g -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$lib/kotlin-stdlib-2.0.20.jar" -d "$dir/cadences.jar" "$dir/Engine.kt" "$dir/TlsCadences.kt" "$src/HunterResiduals.kt" "$src/HunterTceMatch.kt" "$src/PlanetHunterPolicy.kt" "$src/TransitShape.kt" "$src/HunterThirdAlias.kt"
mkdir -p "$dir/A"
java -Xmx900m -cp "$dir/cadences.jar:$lib/kotlin-stdlib-2.0.20.jar" com.synthesis.engine.xilon.TlsCadencesKt "$data" "$dir/manifest.tsv" "$dir/A" > "$dir/rerun-bounds.tsv"
cmp "$dir/rerun-bounds.tsv" "$dir/bounds.tsv"
# install pinned requirements in isolated python environment beforehand; source wheel verified separately.
python3 "$dir/run-tls.py" "$dir" > "$dir/rerun-tls.log" 2> "$dir/rerun-tls-stderr.log"
# Runtime wall seconds are measured, not deterministic. All other fields must match.
diff <(grep '^RECEIPT' "$dir/rerun-tls.log" | cut -f1-12,14-) <(grep '^RECEIPT' "$dir/tls-run.log" | cut -f1-12,14-)
java -Xmx900m -cp "$dir/cadences.jar:$lib/kotlin-stdlib-2.0.20.jar" com.synthesis.engine.xilon.TlsCadencesKt "$data" "$dir/manifest.tsv" "$dir/A" "$dir/tls-nominees.tsv" > "$dir/rerun-tls-heldout.tsv"
cmp "$dir/rerun-tls-heldout.tsv" "$dir/tls-heldout.tsv"
# For QATS source/data obtain original author files into qats/ from
# https://faculty.washington.edu/agol/QATS/ and check recorded digests before running.
(cd "$dir/qats"; sha256sum -c source-sha256.txt; make; ./call_qats kep36.dat 794 794 14; ./call_qats kep36.dat 794 797 14; ./call_qats_indices kep36.dat 55 794 797 14)
# prepare-qats requires same manifest FITS at dir/data; use a symlink to verified data if needed.
python3 "$dir/prepare-qats.py" "$dir" > "$dir/rerun-qats-metadata.tsv"
cmp "$dir/rerun-qats-metadata.tsv" "$dir/qats-grid-metadata.tsv"
g++ -O3 -I"$dir/qats" "$dir/qats/qats.cpp" "$dir/qats-local-driver.cpp" -o "$dir/qats-local-driver"
for tic in 103633434 178352046; do
 "$dir/qats-local-driver" "$dir/qats-$tic.dat" "$dir/qats-$tic-observed-mask.dat" > "$dir/rerun-qats-$tic.tsv"
 cmp "$dir/rerun-qats-$tic.tsv" "$dir/qats-$tic-results.tsv"
done
