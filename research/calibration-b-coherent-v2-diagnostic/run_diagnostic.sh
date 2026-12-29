#!/usr/bin/env bash
# Observation-only diagnostic, synthetic-only. Never transfers FITS or runs astronomy.
set -eu
umask 077
export LC_ALL=C PYTHONUNBUFFERED=1
BASE=311c67846cc7959fdb3869a2c059cbdd2db94c6e
BASE_TREE=9fbccdcd936a786ef6d194516c0923493d384e12
FAILED=8624f1ce0a95b7d90d80775dbdf95fa240850e38
OLD=research/calibration-b-coherent-v1
DIR=research/calibration-b-coherent-v2-diagnostic
KOTLIN_SHA=0352c0a45bd22f80f6b26e485cd04da8047baa5de54865281fb9f89a4a7bcf2a
URL=https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip
test "$#" = 0
test "${GITHUB_REF:-}" = refs/heads/research-calibration-prospective
test "${GITHUB_RUN_ATTEMPT:-}" = 1
test "$(git rev-parse "$BASE^{tree}")" = "$BASE_TREE"
git merge-base --is-ancestor "$FAILED" HEAD
git diff --exit-code "$BASE" HEAD -- app repair_audit >/dev/null
git diff --exit-code "$FAILED" HEAD -- "$OLD" .github/workflows/research-calibration-b-coherent-v1.yml PREREG-CI-COHERENT-B-V1.md >/dev/null
(cd "$OLD" && sha256sum -c PROPOSAL-SHA256.txt >/dev/null)
(cd "$DIR" && sha256sum -c PROPOSAL-SHA256.txt >/dev/null)
test -n "${JAVA_HOME_21_X64:-}"
export JAVA_HOME="$JAVA_HOME_21_X64";export PATH="$JAVA_HOME/bin:$PATH"
java -version 2>&1 | grep -Eq 'version "21([.]|")'
W=$(mktemp -d "$RUNNER_TEMP/coherent-b-diagnostic.XXXXXXXX")
trap 'rm -rf -- "$W"' EXIT
fail(){ echo "$1"; exit 1; }
if ! curl --proto '=https' --proto-redir '=https' -fLsS --retry 0 --connect-timeout 15 --max-time 120 --max-filesize 134217728 "$URL" -o "$W/kotlin.zip" >"$W/compiler.log" 2>&1; then fail COMPILER_DOWNLOAD_FAILED; fi
if ! curl --proto '=https' --proto-redir '=https' -fLsS --retry 0 --connect-timeout 15 --max-time 30 --max-filesize 4096 "$URL.sha256" -o "$W/kotlin.sha" >>"$W/compiler.log" 2>&1; then fail COMPILER_CHECKSUM_UNAVAILABLE; fi
test "$(tr -d '[:space:]' <"$W/kotlin.sha")" = "$KOTLIN_SHA"
printf '%s  %s\n' "$KOTLIN_SHA" "$W/kotlin.zip" | sha256sum -c >/dev/null
unzip -q "$W/kotlin.zip" -d "$W";K="$W/kotlinc/bin/kotlinc"
"$K" -version >"$W/version.log" 2>&1
grep -q 'kotlinc-jvm 2.0.21' "$W/version.log"
if ! python3 "$OLD/prepare_source.py" "$W/src" >"$W/extract.log" 2>&1; then fail PUBLIC_SOURCE_PIN_OR_EXTRACTION_FAILED; fi
if ! python3 "$DIR/instrument.py" "$OLD/CoherentPilot.kt" "$W/Diagnostic.kt" "$W/DiagnosticStages.txt" >"$W/instrument.log" 2>&1; then fail FAILED_SOURCE_OBSERVATION_INSTRUMENTATION_MISMATCH; fi
(cd "$W" && sha256sum -c "$GITHUB_WORKSPACE/$DIR/GENERATED-PINS.txt" >/dev/null)
if ! timeout 180s "$K" -J-Xmx768m "$W/src/"*.kt "$W/Diagnostic.kt" -include-runtime -d "$W/diagnostic.jar" >"$W/compile.log" 2>&1; then fail DIAGNOSTIC_KOTLIN_COMPILE_FAILED; fi
echo CURRENT_SOURCE_AND_DIAGNOSTIC_COMPILER_PIN_PASS
if python3 "$OLD/guard.py" 45 30 1610612736 "$W/synthetic.log" java -Xmx768m -cp "$W/diagnostic.jar" com.synthesis.engine.xilon.DiagnosticKt synthetic; then
    grep -Fxq 'SYNTHETIC_DIAGNOSTIC_PASS; NO_FITS_NO_SCIENCE_EXECUTION' "$W/synthetic.log" || fail SYNTHETIC_DIAGNOSTIC_STATUS_MISSING
    echo SYNTHETIC_DIAGNOSTIC_PASS_NO_REAL_APPROVAL_NO_FITS
    exit 0
fi
# Strict single-line constant enum allowlist. No raw child output, even on failure.
mapfile -t lines < <(grep -Ex 'SYNTHETIC_DIAGNOSTIC_FAILURE; STAGE=[A-Z0-9_]+; CLASS=(INVALID_ARGUMENT|ILLEGAL_STATE|ILLEGAL_ARGUMENT|NULL_POINTER|ARITHMETIC|ASSERTION|OUT_OF_MEMORY|OTHER)' "$W/synthetic.log" || true)
if [[ "${#lines[@]}" = 1 ]]; then
    stage=${lines[0]#*STAGE=}; stage=${stage%%;*}
    if grep -Fxq "$stage" "$W/DiagnosticStages.txt"; then
        printf '%s\n' "${lines[0]}"
        echo SYNTHETIC_DIAGNOSTIC_EXPECTED_FAILURE_NO_REAL_APPROVAL_NO_FITS
        exit 1
    fi
fi
fail SYNTHETIC_DIAGNOSTIC_ABORT_NO_VERIFIED_STAGE_NO_FITS
