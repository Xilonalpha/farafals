#!/usr/bin/env bash
# usage: bash replay.sh /path/to/2a3dc7a/repo /path/to/gradle-8.11.1/lib /path/to/verified-fits-directory
set -euo pipefail
repo=$(realpath "$1"); lib=$(realpath "$2"); data=$(realpath "$3"); dir=$(cd "$(dirname "$0")" && pwd)
[[ $(git -C "$repo" rev-parse HEAD) == 2a3dc7a6d132ed5172e9e1d45d9687f542f160bd ]]
(cd "$repo"; sha256sum -c "$dir/source-sha256.txt")
cd "$repo"
python3 - "$dir" <<'PY'
import importlib.util,sys,pathlib
p='repair_audit/planet_hunter/replay-unpromoted.py'
s=importlib.util.spec_from_file_location('extract',p);m=importlib.util.module_from_spec(s);s.loader.exec_module(m)
(pathlib.Path(sys.argv[1])/'Engine.kt').write_text(m.source())
PY
src="$repo/app/src/main/java/com/synthesis/engine/xilon"
java -Xmx1g -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -classpath "$lib/kotlin-stdlib-2.0.20.jar" -d "$dir/injection.jar" "$dir/Engine.kt" "$dir/injection.kt" "$src/HunterResiduals.kt" "$src/HunterTceMatch.kt" "$src/PlanetHunterPolicy.kt" "$src/TransitShape.kt"
java -Xmx900m -cp "$dir/injection.jar:$lib/kotlin-stdlib-2.0.20.jar" com.synthesis.engine.xilon.InjectionKt "$data" "$dir/injection-manifest.tsv" > "$dir/rerun.tsv"
cmp "$dir/rerun.tsv" "$dir/injection-results.tsv"
echo 'Exact deterministic replay confirmed'
