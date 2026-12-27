#!/bin/bash
source research/hunter-completion-8d86/jvm.sh
python3 "$N/transfer.py" "$out/Transfer.kt"
compile -d "$out/transfer.jar" "$work/Generator.kt" "$out/Transfer.kt"
"$java" -Xmx1300m -cp "$cp:$out/transfer.jar" com.synthesis.engine.xilon.TransferKt . "$work/engine.jar" | tee "$out/transfer.txt"
