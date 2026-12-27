#!/bin/bash
source research/hunter-completion-8d86/jvm.sh
sha256sum --quiet -c "$N/INPUTS.sha256"
compile -d "$out/pairs.jar" "$D/Edge.kt" "$N/Pairs.kt"
vendor="$work/libastropy_bls.so"
lib="$work/circular.so"
mkdir "$out/pairs"
status=0
for group in 0 3; do
    jobs=()
    for i in "$group" "$((group+1))" "$((group+2))"; do
        "$java" -Xmx1000m -cp "$cp:$out/pairs.jar" com.synthesis.engine.xilon.PairsKt \
          "$vendor" "$(sha256sum "$vendor" | cut -d' ' -f1)" "$lib" "$(sha256sum "$lib" | cut -d' ' -f1)" "$out/pairs" "$i" &
        jobs+=("$!")
    done
    for pid in "${jobs[@]}"; do wait "$pid" || status=1; done
done
exit "$status"
