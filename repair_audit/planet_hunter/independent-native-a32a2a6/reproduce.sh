#!/usr/bin/env bash
set -euo pipefail
s="$(cd "$(dirname "$0")" && pwd)"
repo="$(realpath "$1")"
out="$(realpath -m "$2")"
kotlinc="$(command -v "${3:-kotlinc}")"
mkdir -p "$out"
cd "$repo"
test "$(git rev-parse HEAD)" = a32a2a62ff29738a8363203fb437312984298d59
r="$repo/repair_audit/planet_hunter"
e="$repo/app/src/main/java/com/synthesis/engine/xilon"
python3 - "$r" "$out" <<'PY'
import runpy,sys
from pathlib import Path
r,o=map(Path,sys.argv[1:])
(o/'Engine.kt').write_text(runpy.run_path(str(r/'replay-unpromoted.py'))['source']())
PY
"$kotlinc" -include-runtime -d "$out/replay.jar" "$out/Engine.kt" "$r/ShadowRegionReplay.kt" "$e"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
for panel in frozen weak-frozen; do
 while IFS=$'\t' read -r tic sec role scope idx isha url name digest status; do
  [[ "$status" == FITS ]] || continue
  [[ "$name" =~ ^tess[0-9]+-s[0-9]{4}-([0-9]{16})-[0-9]+-s_lc\.fits$ ]]
  id="${BASH_REMATCH[1]}"
  printf -v sect 's%04d' "$sec"
  direct="https://archive.stsci.edu/missions/tess/tid/$sect/${id:0:4}/${id:4:4}/${id:8:4}/${id:12:4}/$name"
  if [[ ! -s "$out/$name" ]]; then
   curl -fsSL --proto '=https' --proto-redir '=https' --max-time 60 --retry 1 "$direct" -o "$out/$name.part"
   echo "$digest  $out/$name.part" |sha256sum -c
   mv "$out/$name.part" "$out/$name"
  fi
  echo "$digest  $out/$name" |sha256sum -c
 done < "$s/$panel.tsv"
 target=replay; [[ "$panel" != weak-frozen ]] || target=weak-replay
 java -Xmx600m -jar "$out/replay.jar" "$out" "$s/$panel.tsv" ULTRA > "$out/$target.tsv"
 diff -u "$s/$target.tsv" "$out/$target.tsv"
done
