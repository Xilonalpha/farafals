#!/usr/bin/env bash
# Run from the workspace root where inputs.tsv's two relative directories should be created.
set -euo pipefail
m="$(cd "$(dirname "$0")" && pwd)/inputs.tsv"
while IFS=$'\t' read -r target tic sA sB fA fB shaA shaB rest; do
 for side in A B; do
  if [[ $side == A ]]; then f=$fA; want=$shaA; else f=$fB; want=$shaB; fi
  n="$(basename "$f")"
  [[ "$n" =~ ^tess[0-9]+-(s[0-9]{4})-([0-9]{16})-[0-9]+-s_lc\.fits$ ]]
  sec=${BASH_REMATCH[1]}; id=${BASH_REMATCH[2]}
  dir="$(dirname "$f")"; mkdir -p "$dir"
  if [[ ! -f $f ]] || ! printf '%s  %s\n' "$want" "$f" | sha256sum --status -c; then
   tmp="$(mktemp "$dir/.tls-fits.XXXXXXXX")"
   if ! curl -fsSL --proto '=https' --proto-redir '=https' --retry 1 --max-time 60 \
      "https://archive.stsci.edu/missions/tess/tid/$sec/${id:0:4}/${id:4:4}/${id:8:4}/${id:12:4}/$n" -o "$tmp" ||
      ! printf '%s  %s\n' "$want" "$tmp" | sha256sum --status -c; then
    curl -fsSL --proto '=https' --proto-redir '=https' --retry 1 --max-time 60 \
         "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F$n" -o "$tmp"
   fi
   printf '%s  %s\n' "$want" "$tmp" | sha256sum -c
   mv "$tmp" "$f"
  fi
  printf '%s  %s\n' "$want" "$f" | sha256sum -c
 done
done < <(tail -n +2 "$m")
