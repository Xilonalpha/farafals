#!/usr/bin/env bash
# Pre-existing synthetic unit parity, never opens real data.
set -eu
umask 077
export LC_ALL=C PYTHONUNBUFFERED=1
BASE=311c67846cc7959fdb3869a2c059cbdd2db94c6e
BASE_TREE=9fbccdcd936a786ef6d194516c0923493d384e12
FAILED=8624f1ce0a95b7d90d80775dbdf95fa240850e38
OLD=research/calibration-b-coherent-v1
DIAGNOSTIC=fcfb7375144dad442221b56b0eb1bcb3eb8022ac
DIAG=research/calibration-b-coherent-v2-diagnostic
DIR=research/calibration-b-coherent-v2-distinct-unit
KOTLIN_SHA=0352c0a45bd22f80f6b26e485cd04da8047baa5de54865281fb9f89a4a7bcf2a
URL=https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip
test "$#" = 0
test "${GITHUB_REF:-}" = refs/heads/research-calibration-prospective
test "${GITHUB_RUN_ATTEMPT:-}" = 1
test "$(git rev-parse "$BASE^{tree}")" = "$BASE_TREE"
git merge-base --is-ancestor "$FAILED" HEAD
git merge-base --is-ancestor "$DIAGNOSTIC" HEAD
git diff --exit-code "$BASE" HEAD -- app repair_audit >/dev/null
git diff --exit-code "$FAILED" HEAD -- "$OLD" .github/workflows/research-calibration-b-coherent-v1.yml PREREG-CI-COHERENT-B-V1.md >/dev/null
(cd "$OLD" && sha256sum -c PROPOSAL-SHA256.txt >/dev/null)
git diff --exit-code "$DIAGNOSTIC" HEAD -- "$DIAG" .github/workflows/research-calibration-b-coherent-v2-diagnostic.yml PREREG-CI-COHERENT-B-DIAGNOSTIC-V3.md >/dev/null
(cd "$DIAG" && sha256sum -c PROPOSAL-SHA256.txt >/dev/null)
sha256sum -c "$DIR/PROPOSAL-SHA256.txt" >/dev/null
test "$(git rev-parse "$BASE:app/src/androidTest/java/com/synthesis/engine/xilon/HunterResidualRegression.kt")" = 231561a498141242a09b4f857032044d8294b0db
test "$(git rev-parse "$BASE:app/src/test/java/com/synthesis/engine/xilon/HunterHeldoutStackTest.kt")" = 7317c94b6b09d379c9e234405a2dfd4116f335ed
printf '%s  %s\n' 'ef17cac12c98007766a4016a62b82a328751a7805478a6296dd0786f33437311' "$DIR/UnitParity.kt" | sha256sum -c >/dev/null
test -n "${JAVA_HOME_21_X64:-}"
export JAVA_HOME="$JAVA_HOME_21_X64";export PATH="$JAVA_HOME/bin:$PATH"
java -version 2>&1 | grep -Eq 'version "21([.]|")'
W=$(mktemp -d "$RUNNER_TEMP/coherent-b-distinct-unit.XXXXXXXX")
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
if ! timeout 180s "$K" -J-Xmx768m "$W/src/"*.kt "$DIR/UnitParity.kt" -include-runtime -d "$W/unit.jar" >"$W/compile.log" 2>&1; then fail DISTINCT_UNIT_KOTLIN_COMPILE_FAILED; fi
echo CURRENT_SOURCE_AND_DISTINCT_UNIT_COMPILER_PIN_PASS
if ! python3 "$OLD/guard.py" 45 30 1610612736 "$W/synthetic.log" java -Xmx768m -cp "$W/unit.jar" com.synthesis.engine.xilon.UnitParityKt synthetic-unit; then fail DISTINCT_UNIT_ASSERTION_OR_RESOURCE_FAILED_NO_FITS; fi
cat >"$W/expected.log" <<'STATUS'
PREEXISTING_MASKED_RESIDUAL_UNIT_SOURCE_PARITY_PASS
PREEXISTING_FIXED_EPHEMERIS_COHERENT_UNIT_SOURCE_PARITY_PASS
SYNTHETIC_UNITS_ONLY_NOT_BLIND_A_GATE_NOT_REAL_PILOT_NOT_FAP
STATUS
cmp -s "$W/expected.log" "$W/synthetic.log" || fail DISTINCT_UNIT_STATUS_MISMATCH_NO_FITS
cat "$W/expected.log"
