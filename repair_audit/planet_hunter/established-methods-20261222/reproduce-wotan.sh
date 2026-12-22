#!/usr/bin/env bash
# Requires JDK17+, Python3 + NumPy/SciPy, network to immutable upstream code.
set -euo pipefail
repo=$(git rev-parse --show-toplevel)
here="$repo/repair_audit/planet_hunter/established-methods-20261222"
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
cd "$temp"
rev=207f4b6ba9224daffeebd4653fc69816836da84f
for f in slider.py location_estimates.py; do
  curl -fsSL "https://raw.githubusercontent.com/hippke/wotan/$rev/wotan/$f" -o "$f"
done
sha256sum -c <<'HASH'
4a4cd210aba2fe9166278efb16dc55f2d041991ac7fe0eac2b00ee0119af4839  slider.py
1f44e887b55f521346cd4f4aacb57db034eaa04f372bf2248f63b6ab814ca7ab  location_estimates.py
HASH
java -m jdk.compiler/com.sun.tools.javac.Main -d . "$repo/app/src/main/java/com/synthesis/engine/xilon/WotanBiweight.java" "$here/Replay.java"
python "$here/verify-wotan-port.py" "$repo/repair_audit/lot106/tess2018292075959-s0004-0000000025155310-0124-s_lc.fits"
