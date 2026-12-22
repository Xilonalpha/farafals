#!/usr/bin/env bash
# Run from repository root with Kotlin compiler 2.2.21 available.
set -euo pipefail
D="$(cd "$(dirname "$0")"&&pwd)"
OUT="$(realpath -m "${1:?pass an external scratch output directory}")"
mkdir -p "$OUT/data" "$OUT/new-output" "$OUT/old-output"
export D OUT
python3 - <<'PY'
import os,csv,pathlib,subprocess,hashlib,concurrent.futures,runpy
d=pathlib.Path(os.environ['D']);o=pathlib.Path(os.environ['OUT'])
rows=[r for name in ['manifest.tsv','old-controls.tsv'] for r in csv.DictReader((d/name).open(),delimiter='\t')]
def fetch(x):
 r,s=x;filename=r['file'+s];name=pathlib.Path(filename);tic=r['tic'].zfill(16);sector=int(r['sector'+s])
 assert filename==name.name and filename.endswith('-s_lc.fits') and tic.isdigit()
 file=o/'data'/name
 if not file.exists():
  temp=file.with_suffix('.part');url=f'https://archive.stsci.edu/missions/tess/tid/s{sector:04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+filename
  subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','90','--retry','2',url,'-o',str(temp)],check=True)
  assert hashlib.sha256(temp.read_bytes()).hexdigest()==r['sha'+s];temp.replace(file)
 assert hashlib.sha256(file.read_bytes()).hexdigest()==r['sha'+s]
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(fetch,[(r,s) for r in rows for s in 'AB']))
src=runpy.run_path('repair_audit/planet_hunter/replay-unpromoted.py')['source']()
(o/'Engine.kt').write_text(src)
PY
E=app/src/main/java/com/synthesis/engine/xilon
"${KOTLINC:-kotlinc}" -include-runtime -d "$OUT/replay.jar" "$OUT/Engine.kt" "$D/ControlReplay.kt"     "$E"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape,HunterReferenceTrend,HunterPhysicalTransitProfile,HunterCrossTrendReview,HunterSecondaryModelShift,HunterCorrelatedTransitDiagnostic,HunterJointTransitDiagnostic}.kt
java -Xmx1g -jar "$OUT/replay.jar" "$OUT/data" "$D/manifest.tsv" "$OUT/new-output" > "$OUT/final-new-replay.tsv"
java -Xmx1g -jar "$OUT/replay.jar" "$OUT/data" "$D/old-controls.tsv" "$OUT/old-output" > "$OUT/final-old-replay.tsv"
cmp "$OUT/final-new-replay.tsv" "$D/final-new-replay.tsv"
cmp "$OUT/final-old-replay.tsv" "$D/final-old-replay.tsv"
