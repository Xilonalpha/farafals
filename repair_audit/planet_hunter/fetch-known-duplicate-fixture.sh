#!/usr/bin/env bash
set -euo pipefail
: "${1:?Provide destination directory}"
repo=$(pwd)
root=$1
mkdir -p "$root"
cp repair_audit/planet_hunter/known-duplicate-fixtures/*.json "$root/"
while read -r hash file; do
    [[ $file == *.fits ]] || continue
    if [[ -f $root/$file ]] && (cd "$root" && printf '%s  %s\n' "$hash" "$file" | sha256sum -c >/dev/null); then
        continue
    fi
    # Official MAST product API, exactly the product identifier pinned in the manifest.
    curl --fail --show-error --silent --location --retry 4 --retry-all-errors \
        --connect-timeout 30 --max-time 300 --proto '=https' --proto-redir '=https' \
        "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F$file" -o "$root/$file.part"
    (cd "$root" && printf '%s  %s\n' "$hash" "$file.part" | sha256sum -c)
    mv "$root/$file.part" "$root/$file"
done < repair_audit/planet_hunter/known-duplicate-SHA256SUMS
(cd "$root" && sha256sum -c "$repo/repair_audit/planet_hunter/known-duplicate-SHA256SUMS")
