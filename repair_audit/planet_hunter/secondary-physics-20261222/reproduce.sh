#!/usr/bin/env bash
# Repository root, Kotlin 2.2.21. Uses frozen A/B products and source metadata.
set -euo pipefail
D="$(cd "$(dirname "$0")"&&pwd)"
OUT="$(realpath -m "${1:?external writable folder}")"
mkdir -p "$OUT/data"
export D OUT
python3 - <<'PY'
import os,csv,pathlib,subprocess,hashlib,concurrent.futures,runpy,shutil
d=pathlib.Path(os.environ['D']);o=pathlib.Path(os.environ['OUT'])
jobs={}
for f in (d/'cohort/manifest.tsv',d/'cohort/regression-manifest.tsv'):
 for r in csv.DictReader(f.open(),delimiter='\t'):
  for side in 'AB':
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
shutil.copyfile(d/'cohort/stars.tsv',o/'stars.tsv')
PY
E=app/src/main/java/com/synthesis/engine/xilon
EXTRA=("$E"/{HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape,HunterReferenceTrend,HunterPhysicalTransitProfile,HunterCrossTrendReview,HunterSecondaryModelShift,HunterCorrelatedTransitDiagnostic,HunterJointTransitDiagnostic,HunterNoiseEstimator,HunterConditionalReview,HunterHeldoutStack,HunterOccultationPhysics}.kt)
"${KOTLINC:-kotlinc}" -include-runtime -d "$OUT/replay.jar" "$OUT/Engine.kt" "$D/SecondaryReplay.kt" "${EXTRA[@]}"
BAND=app/src/main/assets/science/tess-response-function-v2.0.csv
java -XX:-UsePerfData -Xmx1g -jar "$OUT/replay.jar" "$OUT/data" "$D/cohort/manifest.tsv" "$OUT/stars.tsv" "$BAND" > "$OUT/secondary-results-final.tsv"
java -XX:-UsePerfData -Xmx1g -jar "$OUT/replay.jar" "$OUT/data" "$D/cohort/regression-manifest.tsv" "$OUT/stars.tsv" "$BAND" > "$OUT/regression-results-final.tsv"
cmp "$OUT/secondary-results-final.tsv" "$D/secondary-results-final.tsv"
cmp "$OUT/regression-results-final.tsv" "$D/regression-results-final.tsv"
python3 "$D/compare-physics.py" "$OUT" "$BAND"
"${KOTLINC:-kotlinc}" -include-runtime -d "$OUT/geometry.jar" "$OUT/Engine.kt" "$D/GeometryPilot.kt" "${EXTRA[@]}"
java -XX:-UsePerfData -Xmx1g -jar "$OUT/geometry.jar" "$OUT/data" "$D/cohort/manifest.tsv" "$D/cohort/regression-manifest.tsv" "$OUT/stars.tsv" "$OUT/secondary-results-final.tsv" "$OUT/regression-results-final.tsv" > "$OUT/geometry-results.tsv"
cmp "$OUT/geometry-results.tsv" "$D/geometry-results.tsv"
