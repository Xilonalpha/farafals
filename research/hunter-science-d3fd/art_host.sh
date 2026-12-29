#!/bin/bash
set -euo pipefail
L=research/hunter-science-d3fd
art=$(realpath "${1:?art compiler directory}")
host=$(realpath "${2:?prior replay directory}")
outdir=$(realpath -m "${3:?fresh output directory}")
source research/hunter-completion-8d86/jvm.sh "$host" "$outdir"
cp "$L/dv.txt" "$outdir"
while read -r tic sector sha path;do
    [[ "$tic" == 388104525 ]] || continue
    base=$(basename "$path")
    tp=${base/_lc.fits/_tp.fits}
    hash=$(awk -v f="$tp" '$2==f{print $1}' "$L/PIXEL.txt")
    echo "$tic $sector $sha $PWD/$path $hash" >>"$outdir/public.txt"
done < research/hunter-completion-8d86/pairs.txt
# Store local absolute input paths only for JVM execution.
sed -i "s|$PWD/repair_audit/lot106/||g" "$outdir/public.txt"
ln -s "$PWD"/repair_audit/lot106/*388104525*_lc.fits "$PWD"/proof/tpf/*388104525*_tp.fits "$outdir/"
cd "$outdir"
vendor=$host/libastropy_bls.so
circular=$host/circular.so
java -Xmx1900m -cp "$art/engine.jar:$cp" com.synthesis.engine.xilon.ArchiveArtKt "$vendor" "$(sha256sum "$vendor"|cut -d' ' -f1)" "$circular" "$(sha256sum "$circular"|cut -d' ' -f1)" >jvm.txt
grep ART_COMPLETE jvm.txt
