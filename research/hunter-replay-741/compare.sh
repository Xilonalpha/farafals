#!/bin/bash
# Check an already computed run with the pinned local toolchain. Fully offline.
set -euo pipefail
D=research/hunter-replay-741
work=${1:?output directory of run.sh after the checks listed in README.md}
sha256sum --quiet -c "$D/SOURCES.sha256"
sha256sum --quiet -c "$D/ARCHIVES.sha256"
cmp "$D/TOOLCHAIN.sha256" "$work/toolchain.sha256"
cmp "$D/GENERATOR.txt" "$work/generator.log"
python3 "$D/reconstruct.py" "$work/clean" "$work/resumed" | cmp "$D/REPLAY.json" -
python3 "$D/reconstruct.py" "$work/clean" "$work/follow1" "$work/follow2" | cmp "$D/FOLLOW.json" -
python3 "$D/edge.py" "$work" | cmp "$D/EDGE.json" -
for f in REPLAY FOLLOW CONTROLS EVIDENCE NEIGHBORS BOUNDARIES PHYSICAL PHASE EDGE; do
    cmp "$D/$f.json" "$work/$f.json"
    sha256sum "$work/$f.json"
done
echo 'Numerical development checks only. No scientific authorization or calibrated probabilities.'
