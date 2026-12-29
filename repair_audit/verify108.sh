#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
for i in 91 93 94; do python3 "repair_audit/lot${i}_tests/check.py"; done
python3 repair_audit/lot95/verify.py
for i in 96 98 99 100 101 102 103 104 105 106; do python3 "repair_audit/lot$i/check.py"; done
python3 repair_audit/lot102/blind.py
python3 repair_audit/lot104/coverage.py
python3 repair_audit/lot107/pixels.py
cd repair_audit/lot108
sha256sum -c SHA256SUMS
python3 blind.py >"$tmp/results.json"
python3 - "$tmp/results.json" <<'PY'
import json,sys,math
a,b=[json.load(open(f)) for f in ('blind.json',sys.argv[1])]
assert len(a)==len(b)==16
for r,v in zip(a,b):
 for k,x in r.items():
  assert math.isclose(x,v[k],rel_tol=1e-7,abs_tol=1e-9),(r['tic'],k)
PY
python3 evaluate.py
python3 variability.py
python3 check.py
echo 'PASS offline Python suite'
