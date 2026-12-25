#!/usr/bin/env bash
# One bounded synthetic-only run; no live data and no output artifacts.
set -eu
umask 077
export LC_ALL=C
BASE=311c67846cc7959fdb3869a2c059cbdd2db94c6e
BASE_TREE=9fbccdcd936a786ef6d194516c0923493d384e12
COMPILER_SHA=0352c0a45bd22f80f6b26e485cd04da8047baa5de54865281fb9f89a4a7bcf2a
DIR=research/calibration-prospective
URL=https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip
test "${GITHUB_REF:-}" = refs/heads/research-calibration-prospective
test "${GITHUB_RUN_ATTEMPT:-}" = 1
test "$(git rev-parse "$BASE^{tree}")" = "$BASE_TREE"
git merge-base --is-ancestor "$BASE" HEAD
git diff --exit-code "$BASE" HEAD -- app repair_audit >/dev/null
# Other research studies may legitimately coexist on the same research branch.
# This original test's four immutable source files are still bound to their exact commit.
ORIGINAL=99496a5084c13a858cf230a6d013c516cbda90e1
git merge-base --is-ancestor "$ORIGINAL" HEAD
git diff --exit-code "$ORIGINAL" HEAD --   "$DIR/ExperimentalTerminal.kt" "$DIR/ExperimentalTerminalTest.kt"   "$DIR/ActualSourceBoundary.kt" "$DIR/prepare_slice.py" >/dev/null
# Verify byte-identical preregistered source.
(cd "$DIR" && sha256sum -c SOURCE-SHA256SUMS.txt >/dev/null)
test -n "${JAVA_HOME_21_X64:-}"
export JAVA_HOME="$JAVA_HOME_21_X64"
export PATH="$JAVA_HOME/bin:$PATH"
java -version 2>&1 | grep -Eq 'version "21([.]|")'
W=$(mktemp -d "$RUNNER_TEMP/experimental-terminal.XXXXXXXX")
trap 'rm -rf -- "$W"' EXIT
echo "SOURCE_AND_BRANCH_PIN_PASS"
# Version + archive pin + independent official checksum confirmation.
if ! curl --proto '=https' --proto-redir '=https' -fLsS --retry 0 --connect-timeout 15 --max-time 120 --max-filesize 134217728 "$URL" -o "$W/kotlin.zip" >"$W/download.out" 2>"$W/download.err"; then echo "COMPILER_DOWNLOAD_FAILED"; exit 1; fi
if ! curl --proto '=https' --proto-redir '=https' -fLsS --retry 0 --connect-timeout 15 --max-time 30 --max-filesize 4096 "$URL.sha256" -o "$W/kotlin.zip.sha256" >>"$W/download.out" 2>>"$W/download.err"; then echo "OFFICIAL_CHECKSUM_UNAVAILABLE"; exit 1; fi
official=$(tr -d '[:space:]' <"$W/kotlin.zip.sha256")
test "$official" = "$COMPILER_SHA"
printf '%s  %s\n' "$COMPILER_SHA" "$W/kotlin.zip" | sha256sum -c >/dev/null
unzip -q "$W/kotlin.zip" -d "$W"
K="$W/kotlinc/bin/kotlinc"
"$K" -version >"$W/version.log" 2>&1
grep -q 'kotlinc-jvm 2.0.21' "$W/version.log"
echo "EXACT_KOTLIN_2_0_21_PASS"
if ! python3 "$DIR/prepare_slice.py" "$W/Engine.kt" >"$W/slice.log" 2>&1; then echo "SOURCE_EXTRACTION_FAILED"; exit 1; fi
# Use exact inherited extractor and no mathematical stubs. Compile resource cap separate from execution.
ENGINE=app/src/main/java/com/synthesis/engine/xilon
if ! timeout 180s "$K" -J-Xmx768m "$W/Engine.kt" "$ENGINE/TransitShape.kt" "$ENGINE/PlanetHunterPolicy.kt" "$DIR/ExperimentalTerminal.kt" "$DIR/ExperimentalTerminalTest.kt" "$DIR/ActualSourceBoundary.kt" -include-runtime -d "$W/test.jar" >"$W/compile.log" 2>&1; then echo "KOTLIN_COMPILE_FAILED"; exit 1; fi
echo "KOTLIN_NUMERICAL_SLICE_COMPILE_PASS"
if ! timeout 90s java -Xmx128m -cp "$W/test.jar" com.synthesis.engine.xilon.ActualSourceBoundaryKt >"$W/test.log" 2>&1; then echo "SYNTHETIC_KOTLIN_TEST_FAILED"; exit 1; fi
grep -Fxq 'PASS_COUNT=16; GENERATED=12; SAME_SEED_REPEAT=1; NO_FLIGHT_OR_CALIBRATION' "$W/test.log"
grep -Fxq 'ACTUAL_SOURCE_BOUNDARY_PASS; NOT_FULL_WORKER_PARITY' "$W/test.log"
# The deterministic tests assert analytic covariance and tail arithmetic; no generated science values leave private temp.
echo "SYNTHETIC_MECHANICS_16_OF_16_AND_ACTUAL_BOUNDARY_PASS"
echo "NOT_FLIGHT_VALIDATION_NOT_FAP_NOT_FULL_WORKER_PARITY"
