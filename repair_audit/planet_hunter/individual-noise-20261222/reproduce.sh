#!/usr/bin/env bash
# Run from repository root with celerite2==0.3.2/Numpy and Kotlin 2.2.21.
set -euo pipefail
D="$(cd "$(dirname "$0")"&&pwd)"
OUT="$(realpath -m "${1:?pass scratch output directory}")"
mkdir -p "$OUT"/{data,fits}
export D OUT
python3 - <<'PY'
import runpy, os, pathlib,csv,subprocess,hashlib,concurrent.futures
d=pathlib.Path(os.environ['D']);o=pathlib.Path(os.environ['OUT'])
rows=[r for r in csv.DictReader((d.parent/'cross-trend-review-20261222'/'manifest.tsv').open(),delimiter='\t') if r['tic'] in ['39903405','178284729']]
def fetch(t):
 r,s=t;tic=r['tic'].zfill(16);sector=int(r['sector'+s]);filename=r['file'+s]
 url=f'https://archive.stsci.edu/missions/tess/tid/s{sector:04}/'+'/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+filename
 dest=o/'fits'/filename
 if not dest.exists():subprocess.run(['curl','-fsSL','--retry','2','--max-time','90',url,'-o',str(dest)],check=True)
 assert hashlib.sha256(dest.read_bytes()).hexdigest()==r['sha'+s]
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex:list(ex.map(fetch,[(r,s) for r in rows for s in 'AB']))
(o/'Engine.kt').write_text(runpy.run_path('repair_audit/planet_hunter/replay-unpromoted.py')['source']())
PY
E=app/src/main/java/com/synthesis/engine/xilon
"${KOTLINC:-kotlinc}" -include-runtime -d "$OUT/noise.jar" "$D/NoiseReplay.kt" "$E"/{HunterNoiseEstimator,HunterCorrelatedTransitDiagnostic,HunterJointTransitDiagnostic}.kt
"${KOTLINC:-kotlinc}" -include-runtime -d "$OUT/real.jar" "$OUT/Engine.kt" "$D/RealReplay.kt" "$E"/{HunterNoiseEstimator,HunterCorrelatedTransitDiagnostic,HunterJointTransitDiagnostic,HunterResiduals,HunterTceMatch,PlanetHunterPolicy,TransitShape}.kt
python3 "$D/generate.py" "$OUT/data"
cd "$OUT"
java -jar noise.jar data/synthetic-*.tsv >synthetic-results.tsv
python3 "$D/compare.py" synthetic-results.tsv >synthetic-celerite2.tsv
P="$D/../cross-trend-review-20261222"
java -Xmx1g -jar real.jar "$P/manifest.tsv" "$P/final-new-replay.tsv" fits data >real-results.tsv
python3 "$D/compare.py" real-results.tsv >real-celerite2.tsv
