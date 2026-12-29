#!/usr/bin/env bash
set -euo pipefail
# Usage: reproduce.sh <private scratch> <kotlin compiler jars classpath>
HERE=$(cd "$(dirname "$0")" && pwd)
WORK=$(realpath -m "$1"); CP="$2"; mkdir -p "$WORK"; cd "$WORK"
cp "$HERE"/{Replay.kt,Engine.kt,HunterResiduals.kt,HunterTceMatch.kt,TransitShape.kt,PlanetHunterPolicy.kt,HunterThirdAlias.kt,blind.py,no-downsample.py,panel.tsv,bounds.tsv,PROTOCOL.md,DIAGNOSTIC-PROTOCOL.md} .
git clone https://github.com/kment/GERBLS.git
git -C GERBLS checkout ab7f3bc0ded2658b2c4c54f82f98379ba8ee2dcd
CC=gcc CXX=g++ python3 -m pip install --target python ./GERBLS
mkdir -p fits cadences
cat > fetch.py <<'PY'
import csv,pathlib,subprocess,hashlib,sys
side=sys.argv[1]
for r in csv.DictReader(open('panel.tsv'),delimiter='\t'):
 name=r['file'+side]; t=pathlib.Path('fits')/name
 s=r['sector'+side].zfill(4);tic=r['tic'].zfill(16)
 url='https://stpubdata.s3.amazonaws.com/tess/public/tid/s'+s+'/'+('/'.join(tic[i:i+4] for i in range(0,16,4)))+'/'+name
 subprocess.run(['curl','--proto','=https','--fail','--silent','--show-error','--max-time','60',url,'-o',str(t)],check=True)
 assert hashlib.sha256(t.read_bytes()).hexdigest()==r['sha'+side]
PY
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$CP" {Engine,HunterResiduals,HunterTceMatch,TransitShape,PlanetHunterPolicy,HunterThirdAlias,Replay}.kt -d replay.jar
python3 fetch.py A
java -Xmx384m -cp "replay.jar:$CP" com.synthesis.engine.xilon.ReplayKt fits panel.tsv cadences > A-receipts.tsv
sha256sum cadences/*.tsv > A-cadences.sha256
PYTHONPATH="$WORK/python" python3 blind.py
sha256sum nominees.tsv PROTOCOL.md bounds.tsv panel.tsv A-cadences.sha256 > frozen-before-B.sha256
python3 fetch.py B
java -Xmx384m -cp "replay.jar:$CP" com.synthesis.engine.xilon.ReplayKt fits panel.tsv cadences nominees.tsv > B-results.tsv
sha256sum -c A-cadences.sha256
PYTHONPATH="$WORK/python" python3 no-downsample.py
java -Xmx384m -cp "replay.jar:$CP" com.synthesis.engine.xilon.ReplayKt fits panel.tsv cadences nominees-no-downsample.tsv > B-no-downsample.tsv
