#!/usr/bin/env bash
# Identical secret-free source/runtime preflight in both jobs.
set -euo pipefail
[[ "${HATS_MANIFEST_SHA256:-}" =~ ^[a-f0-9]{64}$ ]]
printf '%s  %s\n' "$HATS_MANIFEST_SHA256" 'research/mast-gaia-hats-private-protected-v1/SHA256SUMS.txt' | sha256sum -c -
sha256sum --status -c research/mast-gaia-hats-private-protected-v1/SHA256SUMS.txt
sha256sum --status -c research/mast-gaia-hats-private-bulk-v1/SHA256SUMS.txt
python -c 'import platform; assert platform.python_version()=="3.12.12" and platform.machine()=="x86_64"'
case "$(/usr/bin/openssl version)" in 'OpenSSL 3.'*) ;; *) exit 1 ;; esac
python -m venv "$RUNNER_TEMP/hats-protected-venv"
"$RUNNER_TEMP/hats-protected-venv/bin/python" -m pip --isolated install --index-url https://pypi.org/simple --retries 0 --timeout 20 --no-cache-dir --disable-pip-version-check --only-binary=:all: --require-hashes --no-deps -r research/mast-gaia-hats-schema-v1/requirements-lock.txt
"$RUNNER_TEMP/hats-protected-venv/bin/python" -m pip check
echo "HATS_PY=$RUNNER_TEMP/hats-protected-venv/bin/python" >> "$GITHUB_ENV"
echo SHARED_PREFLIGHT_PASS
