#!/bin/bash
source research/hunter-completion-8d86/jvm.sh
L=research/hunter-science-d3fd
sed '/^private fun perform(/,$d' "$out/Multiple.kt" >"$out/LongFit.kt"
cat "$L/LongFit.kt" >>"$out/LongFit.kt"
compile -d "$out/long.jar" "$out/LongFit.kt"
"$java" -Xmx2100m -cp "$cp:$out/long.jar" com.synthesis.engine.xilon.LongFitKt "$out"
