#!/usr/bin/env bash
# Run from repository root with Kotlin compiler 2.2.21 available; no catalog write.
set -euo pipefail
D="$(cd "$(dirname "$0")"&&pwd)"
OUT="$(realpath -m "${1:?external writable folder}")"
mkdir -p "$OUT/data"
export D OUT
python3 - <<'PY'
import os,csv,pathlib,subprocess,hashlib,concurrent.futures,runpy
d=pathlib.Path(os.environ['D']);o=pathlib.Path(os.environ['OUT'])
base=d.parent/'cross-trend-review-20261222'
jobs={}
for f,sides in [(base/'manifest.tsv','AB'),(base/'old-controls.tsv','AB'),(d/'cohort/manifest.tsv','AB'),(d/'cohort/multi-manifest.tsv','ABC')]:
 for r in csv.DictReader(f.open(),delimiter='\t'):
  for side in sides:
   job=(r['tic'],r['sector'+side],r['sha'+side]);name=r['file'+side]
   assert name==pathlib.Path(name).name and name.endswith('-s_lc.fits')
   assert name not in jobs or jobs[name]==job
   jobs[name]=job
def fetch(item):
 name,(tic,sector,sha)=item;tic=tic.zfill(16);f=o/'data'/name
 if not f.exists():
  temp=f.with_suffix('.part');url=f'https://archive.stsci.edu/missions/tess/tid/s{int(sector):04d}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+name
  subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','90','--retry','2',url,'-o',str(temp)],check=True)
  assert hashlib.sha256(temp.read_bytes()).hexdigest()==sha;temp.replace(f)
 assert hashlib.sha256(f.read_bytes()).hexdigest()==sha
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(fetch,jobs.items()))
(o/'Engine.kt').write_text(runpy.run_path('repair_audit/planet_hunter/replay-unpromoted.py')['source']())
PY
E=app/src/main/java/com/synthesis/engine/xilon
EXTRA=("$E"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape,HunterReferenceTrend,HunterPhysicalTransitProfile,HunterCrossTrendReview,HunterSecondaryModelShift,HunterCorrelatedTransitDiagnostic,HunterJointTransitDiagnostic,HunterNoiseEstimator,HunterConditionalReview,HunterHeldoutStack}.kt)
"${KOTLINC:-kotlinc}" -include-runtime -d "$OUT/diag.jar" "$OUT/Engine.kt" "$D/DiagnosticReplay.kt" "${EXTRA[@]}"
"${KOTLINC:-kotlinc}" -include-runtime -d "$OUT/multi.jar" "$OUT/Engine.kt" "$D/MultiSectorReplay.kt" "${EXTRA[@]}"
java -XX:-UsePerfData -Xmx1g -jar "$OUT/diag.jar" "$OUT/data" "$D/../cross-trend-review-20261222/manifest.tsv" "$OUT/old-conditional.tsv" > "$OUT/old-gates.tsv"
java -XX:-UsePerfData -Xmx1g -jar "$OUT/diag.jar" "$OUT/data" "$D/cohort/manifest.tsv" "$OUT/new-conditional.tsv" > "$OUT/new-gates.tsv"
java -XX:-UsePerfData -Xmx1g -jar "$OUT/diag.jar" "$OUT/data" "$D/../cross-trend-review-20261222/old-controls.tsv" "$OUT/regression-conditional.tsv" > "$OUT/regression-gates.tsv"
java -XX:-UsePerfData -Xmx1g -jar "$OUT/multi.jar" "$OUT/data" "$D/cohort/multi-manifest.tsv" "$OUT/new-gates.tsv" > "$OUT/multi-stack.tsv"
for f in old-conditional.tsv old-gates.tsv new-conditional.tsv new-gates.tsv multi-stack.tsv regression-gates.tsv regression-conditional.tsv; do cmp "$OUT/$f" "$D/$f"; done
