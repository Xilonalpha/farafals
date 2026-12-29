#!/usr/bin/env bash
set -eu
umask 077
export LC_ALL=C
BASE=311c67846cc7959fdb3869a2c059cbdd2db94c6e
PREVIOUS=af9b04266c1eea290b91bf6d8932806d921915f8
DIR=research/calibration-tpf-source-v3
test "${GITHUB_REF:-}" = refs/heads/research-calibration-prospective
test "${GITHUB_RUN_ATTEMPT:-}" = 1
git merge-base --is-ancestor "$PREVIOUS" HEAD
git diff --exit-code "$BASE" HEAD -- app repair_audit >/dev/null
git diff --name-only "$PREVIOUS" HEAD | while IFS= read -r p; do
  case "$p" in research/calibration-tpf-source-v3/*|.github/workflows/research-calibration-tpf-source-v3.yml) ;; *) exit 1 ;; esac
done
(cd "$DIR" && sha256sum -c SOURCE-SHA256SUMS.txt >/dev/null)
# No artifacts or caching. Use bounded private runner temp; original bytes removed after each test.
timeout 142s python3 -I "$DIR/check_source.py"
