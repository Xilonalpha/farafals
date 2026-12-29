#!/bin/bash
set -euo pipefail
export OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1
CP=$(printf '%s:' "$PWD"/jars/*.jar)
for n in $(seq 1 190); do
  [ -d /tmp/ger-after/gerbls ] && [ -d /tmp/ger-original/gerbls ] && sha256sum -c A-cadences.sha256 >/dev/null 2>&1 && break
  sleep 3
done
PYTHONPATH=/tmp/ger-original python blind.py >old-A.log 2>old-A.err
mv nominees.tsv nominees-original.tsv
PYTHONPATH=/tmp/ger-after python blind.py >patched-A.log 2>patched-A.err
mv nominees.tsv nominees-patched.tsv
PYTHONPATH=/tmp/ger-after python no-downsample.py >nonds-A.log 2>nonds-A.err
sha256sum nominees-{original,patched,no-downsample}.tsv panel.tsv bounds.tsv A-cadences.sha256 >frozen-before-B.sha256
python fetch.py B > fetch-B.tsv
sha256sum -c frozen-before-B.sha256
for arm in original patched no-downsample; do
 java -Xmx384m -cp "replay.jar:$CP" com.synthesis.engine.xilon.ReplayKt fits panel.tsv cadences "nominees-$arm.tsv" > "B-stage-$arm.tsv"
done
