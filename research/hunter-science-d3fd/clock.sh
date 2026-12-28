#!/bin/bash
source research/hunter-completion-8d86/jvm.sh
L=research/hunter-science-d3fd
compile -d "$out/clock.jar" "$L/ClockNoise.kt"
python3 "$L/clock.py" "$out" train >"$out/training-only-A.txt"
"$java" -Xmx1g -cp "$out/clock.jar:$cp" com.synthesis.engine.xilon.ClockNoiseKt "$out/training-only-A.txt" >"$out/NOISE.json"
python3 "$L/clock.py" "$out" "$out/NOISE.json" >"$out/CLOCK.json"
