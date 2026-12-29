#!/usr/bin/env bash
# Run from exact repository root, Kotlin 2.2.21, historical commit accessible.
set -euo pipefail
D="$(cd "$(dirname "$0")"&&pwd)"
OUT="$(realpath -m "${1:?external writable folder}")"
mkdir -p "$OUT"
F="$OUT/tic110996418-s46-lc.fits"
if [ ! -f "$F" ]; then
  curl -fsSL --retry 2 --max-time 120 'https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2Ftess2021336043614-s0046-0000000110996418-0217-s_lc.fits' -o "$F.part"
  mv "$F.part" "$F"
fi
echo "939adcf57af0bd9b8ca1a1e4adbf5f467e871138d4bf19e74142c8d0e32072f0  $F" | sha256sum -c
export D OUT
python3 - <<'PY'
import os,runpy,subprocess
from pathlib import Path
out=Path(os.environ['OUT'])
curr=runpy.run_path('repair_audit/planet_hunter/replay-unpromoted.py')['source']()
out.joinpath('Engine.kt').write_text(curr)
old=subprocess.check_output(['git','show','e049660ae39d51beebd824f571fc4fced619fd3f:app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt']).decode()
out.joinpath('OldEngine.kt').write_text(runpy.run_path('repair_audit/residual_replay/fap_method_pilot.py')['engine_slice'](old))
line='val exact = if (preserveNativeSampling) CenteredMedianWindow() else null'
assert curr.count(line)==1
out.joinpath('AblatedEngine.kt').write_text(curr.replace(line,'val exact: CenteredMedianWindow? = null'))
PY
E=app/src/main/java/com/synthesis/engine/xilon
EXTRA=("$E"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt)
K="${KOTLINC:-kotlinc}"
"$K" -include-runtime -d "$OUT/current.jar" "$OUT/Engine.kt" "$D/NativeTicReplay.kt" "${EXTRA[@]}"
"$K" -include-runtime -d "$OUT/old.jar" "$OUT/OldEngine.kt" "$D/NativeTicReplay.kt" "$E/TransitShape.kt"
"$K" -include-runtime -d "$OUT/swap.jar" "$OUT/Engine.kt" "$D/SwapReplay.kt" "${EXTRA[@]}"
"$K" -include-runtime -d "$OUT/ablation.jar" "$OUT/AblatedEngine.kt" "$D/NativeTicReplay.kt" "${EXTRA[@]}"
java -XX:-UsePerfData -jar "$OUT/current.jar" "$F" > "$OUT/current-result.log"
java -XX:-UsePerfData -jar "$OUT/old.jar" "$F" "$OUT/historical-rows.tsv" > "$OUT/historical-result.log"
java -XX:-UsePerfData -jar "$OUT/swap.jar" "$OUT/historical-rows.tsv" > "$OUT/swap-result.log"
java -XX:-UsePerfData -jar "$OUT/ablation.jar" "$F" > "$OUT/ablation-result.log"
for f in current-result.log historical-result.log swap-result.log ablation-result.log;do cmp "$OUT/$f" "$D/$f";done
