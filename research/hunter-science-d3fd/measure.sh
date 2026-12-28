#!/bin/bash
source research/hunter-completion-8d86/jvm.sh
L=research/hunter-science-d3fd
sha256sum --quiet -c "$N/INPUTS.sha256"
python3 "$N/transfer.py" "$out/Transfer.kt"
python3 "$L/specialize.py" "$out"
compile -d "$out/multi.jar" "$D/Edge.kt" "$out/Multiple.kt" "$work/Generator.kt" "$out/Innovations.kt"
cp="$cp:$out/multi.jar"
mkdir "$out/multi"
"$java" -Xmx1000m -cp "$cp" com.synthesis.engine.xilon.InnovationsKt . "$work/engine.jar" >"$out/innovations.txt" &
diagnostic=$!
vendor="$work/libastropy_bls.so"
lib="$work/circular.so"
status=0
for group in 0 3 6; do
    jobs=()
    for i in "$group" "$((group+1))" "$((group+2))"; do
        if ((i>=7)); then break; fi
        "$java" -Xmx1050m -cp "$cp" com.synthesis.engine.xilon.MultipleKt           "$vendor" "$(sha256sum "$vendor" | cut -d' ' -f1)" "$lib" "$(sha256sum "$lib" | cut -d' ' -f1)" "$out/multi" "$i" &
        jobs+=("$!")
    done
    for pid in "${jobs[@]}"; do wait "$pid" || status=1; done
done
wait "$diagnostic" || status=1
exit "$status"
