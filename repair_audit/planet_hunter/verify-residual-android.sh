#!/usr/bin/env bash
set -euo pipefail
mkdir -p hunter-residual-evidence
log=hunter-residual-evidence/android-residual.log
trap 'adb logcat -d -s "HunterResidualCI:I" "*:S" >"$log" || true' EXIT
adb logcat -c
bash ./gradlew :app:connectedDebugAndroidTest --stacktrace \
  -Pandroid.testInstrumentationRunnerArguments.class=com.synthesis.HunterResidualDeviceTest \
  -Pandroid.testInstrumentationRunnerArguments.hunterResidual=true
adb logcat -d -s 'HunterResidualCI:I' '*:S' >"$log"
grep -q HUNTER_RESIDUAL_DEVICE_TEST_EXECUTED "$log"
grep -q HUNTER_DURABLE_BLS_REAL_FITS_EXECUTED "$log"
grep -q 'HUNTER_GRID_DEVICE_COMPARISON resolution=STANDARD ' "$log"
grep -q 'HUNTER_GRID_DEVICE_COMPARISON resolution=HALF_CELL_REVIEW ' "$log"
