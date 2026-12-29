#!/usr/bin/env bash
# Research only; one bounded run; public aggregate results, no uploaded raw files.
set -eu
MODE="${1:-synthetic}"
if [[ "$MODE" == synthetic ]]; then test "$#" -le 1; elif [[ "$MODE" == real ]]; then test "$#" = 3; else exit 1; fi
umask 077
export LC_ALL=C PYTHONUNBUFFERED=1
BASE=311c67846cc7959fdb3869a2c059cbdd2db94c6e
BASE_TREE=9fbccdcd936a786ef6d194516c0923493d384e12
DIR=research/calibration-b-coherent-v1
KOTLIN_SHA=0352c0a45bd22f80f6b26e485cd04da8047baa5de54865281fb9f89a4a7bcf2a
URL=https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip
test "${GITHUB_REF:-}" = refs/heads/research-calibration-prospective
test "${GITHUB_RUN_ATTEMPT:-}" = 1
test "$(git rev-parse "$BASE^{tree}")" = "$BASE_TREE"
git merge-base --is-ancestor "$BASE" HEAD
git diff --exit-code "$BASE" HEAD -- app repair_audit >/dev/null
(cd "$DIR" && sha256sum -c PROPOSAL-SHA256.txt >/dev/null)
test -n "${JAVA_HOME_21_X64:-}"
export JAVA_HOME="$JAVA_HOME_21_X64";export PATH="$JAVA_HOME/bin:$PATH"
java -version 2>&1 | grep -Eq 'version "21([.]|")'
W=$(mktemp -d "$RUNNER_TEMP/coherent-b-pilot.XXXXXXXX")
trap 'rm -rf -- "$W"' EXIT
fail(){ echo "$1"; exit 1; }
if [[ "$MODE" == real ]]; then
  PRE_RUN="$2"; PRE_SHA="$3"
  [[ "$PRE_RUN" =~ ^[0-9]+$ && "$PRE_SHA" =~ ^[0-9a-f]{40}$ ]] || fail INVALID_SYNTHETIC_RUN_PIN
  git merge-base --is-ancestor "$PRE_SHA" HEAD
  git diff --exit-code "$PRE_SHA" HEAD -- "$DIR" >/dev/null || fail PILOT_CODE_CHANGED_AFTER_SYNTHETIC
  # Exact preceding public successful synthetic-only run; no private inputs or tokens.
  if ! curl --proto '=https' --proto-redir '=https' -fLsS --retry 0 --connect-timeout 10 --max-time 20 --max-filesize 1048576 "https://api.github.com/repos/Xilonalpha/farafals/actions/runs/$PRE_RUN" -o "$W/synthetic-ci.json" >"$W/synthetic-ci.log" 2>&1; then fail SYNTHETIC_CI_PROOF_UNAVAILABLE; fi
  if ! python3 - "$W/synthetic-ci.json" "$PRE_SHA" "$PRE_RUN" <<'PYVERIFY'
import json,sys
x=json.load(open(sys.argv[1]))
assert str(x['id'])==sys.argv[3] and x['head_sha']==sys.argv[2]
assert x['head_branch']=='research-calibration-prospective' and x['status']=='completed'
assert x['conclusion']=='success' and x['event']=='push' and x['run_attempt']==1
assert x['path'].split('@',1)[0]=='.github/workflows/research-calibration-b-coherent-v1.yml'
PYVERIFY
  then fail SYNTHETIC_CI_PROOF_MISMATCH; fi
  echo VERIFIED_PRIOR_SYNTHETIC_ONLY_CI_PASS
fi
if ! curl --proto '=https' --proto-redir '=https' -fLsS --retry 0 --connect-timeout 15 --max-time 120 --max-filesize 134217728 "$URL" -o "$W/kotlin.zip" >"$W/compiler.log" 2>&1; then fail COMPILER_DOWNLOAD_FAILED; fi
if ! curl --proto '=https' --proto-redir '=https' -fLsS --retry 0 --connect-timeout 15 --max-time 30 --max-filesize 4096 "$URL.sha256" -o "$W/kotlin.sha" >>"$W/compiler.log" 2>&1; then fail COMPILER_CHECKSUM_UNAVAILABLE; fi
test "$(tr -d '[:space:]' <"$W/kotlin.sha")" = "$KOTLIN_SHA"
printf '%s  %s\n' "$KOTLIN_SHA" "$W/kotlin.zip" | sha256sum -c >/dev/null
unzip -q "$W/kotlin.zip" -d "$W";K="$W/kotlinc/bin/kotlinc"
"$K" -version >"$W/version.log" 2>&1
grep -q 'kotlinc-jvm 2.0.21' "$W/version.log"
if ! python3 "$DIR/prepare_source.py" "$W/src" >"$W/extract.log" 2>&1; then fail PUBLIC_SOURCE_PIN_OR_EXTRACTION_FAILED; fi
if ! timeout 180s "$K" -J-Xmx768m "$W/src/"*.kt "$DIR/CoherentPilot.kt" -include-runtime -d "$W/pilot.jar" >"$W/compile.log" 2>&1; then fail KOTLIN_COMPILE_FAILED; fi
echo CURRENT_SOURCE_AND_COMPILER_PIN_PASS
if ! python3 "$DIR/guard.py" 45 30 1610612736 "$W/synthetic.log" java -Xmx768m -cp "$W/pilot.jar" com.synthesis.engine.xilon.CoherentPilotKt synthetic; then fail SYNTHETIC_ACTUAL_ADAPTER_PARITY_FAILED; fi
grep -Fxq PILOT_SYNTHETIC_ACTUAL_ADAPTER_PARITY_PASS "$W/synthetic.log" || fail SYNTHETIC_STATUS_MISSING
echo PILOT_SYNTHETIC_ACTUAL_ADAPTER_PARITY_PASS
if [[ "$MODE" == synthetic ]]; then echo SYNTHETIC_ONLY_NO_FITS_NO_SCIENCE_EXECUTION; exit 0; fi
# Infrastructure stage separate from the bounded numerical pilot. One official PyPI route,
# exact core versions; transitive binary resolver receipts remain temporary, no historical binary claim.
python3 -m venv "$W/venv" >"$W/venv.log" 2>&1 || fail PYTHON_VENV_UNAVAILABLE
if ! timeout 150s "$W/venv/bin/python" -m pip install --disable-pip-version-check --no-cache-dir --only-binary=:all: --index-url https://pypi.org/simple --retries 0 --timeout 15 --report "$W/install.json" numpy==2.5.5 astropy==8.0.3 >"$W/deps.log" 2>&1; then fail INJECTION_DEPENDENCIES_UNAVAILABLE; fi
# Public original transfer/hashes + synthetic file integrity. Private temp only.
if ! timeout 60s "$W/venv/bin/python" "$DIR/prepare_inputs.py" "$W/data" >"$W/prepare.log" 2>&1; then fail PUBLIC_INPUT_OR_INJECTION_CHECK_FAILED; fi
grep -Fxq 'PUBLIC_ORIGINAL_HASH_AND_LABELLED_INJECTION_CHECKS_PASS; PRODUCTS=4; PAIRS=12; ARTIFICIAL_POSITIVE=10; UNMODIFIED_NOT_NULL=2' "$W/prepare.log" || fail INCOMPLETE_INPUTS
echo EXACT_PUBLIC_PRODUCTS_AND_LABELLED_SYNTHETIC_INPUTS_PASS
if ! python3 "$DIR/guard.py" 180 120 1610612736 "$W/pilot.log" java -Xmx768m -cp "$W/pilot.jar" com.synthesis.engine.xilon.CoherentPilotKt "$W/data/pairs.tsv"; then fail BOUNDED_REAL_PILOT_INCOMPLETE_OR_PARITY_FAILED; fi
# Exactly one allowlisted aggregate line. Never cat raw child log (errors may contain target names).
line=$(grep -Ex 'AGGREGATE_EXPERIMENTAL_ONLY; INTENDED=12; COMPLETE=12; DIRECT_SOURCE_PARITY=12; ARTIFICIAL_POSITIVE=10; UNMODIFIED_NOT_NULL=2; A_QUALIFIED_PLUS_MORPH=[0-9]+; STRICT_NUMERIC_POSITIVES=[0-9]+; MATCHED_NUMERIC_POSITIVES=[0-9]+; CONTROL_ALERT_POSITIVES=[0-9]+; COHERENT_COMPLETE_POSITIVES=[0-9]+; COHERENT_HYPOTHESIS_REVIEW_ONLY=[0-9]+; PROMOTIONS=0' "$W/pilot.log")
test "$(printf '%s\n' "$line" | wc -l)" = 1
echo "$line"
echo NOT_HISTORIC_BINARY_PARITY_NOT_FULL_WORKER_NOT_SCIENTIFIC_ACCEPTANCE_NOT_FAP
