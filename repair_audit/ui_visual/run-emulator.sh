#!/usr/bin/env bash
# Real emulator screen captures; pull while APK is still installed.
set -euo pipefail
out="$PWD/repair_audit/ui_visual/evidence"
mkdir -p "$out"
height=800
if [[ "$AUDIT_WIDTH" -ge 600 ]]; then height=960; fi
adb shell wm density 160
adb shell wm size "${AUDIT_WIDTH}x${height}"
adb shell settings put system font_scale "$AUDIT_FONT"
adb shell input keyevent 82
{ adb shell wm size; adb shell wm density; adb shell settings get system font_scale; df -h "$HOME"; } > "$out/device.txt"

phase() {
  local stage="$1" dir="$2" rc=0 appapk testapk loc
  mkdir -p "$out/$stage"
  git -C "$dir" rev-parse HEAD > "$out/$stage/commit.txt"
  (cd "$dir"; bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --stacktrace) \
    > "$out/$stage/gradle.log" 2>&1 || rc=$?
  grep -m 18 -Ei '^e:|\* What went wrong|> Task .*FAILED|^> .*error|no space left|BUILD (FAILED|SUCCESSFUL)' "$out/$stage/gradle.log" || true
  if [[ "$rc" == 0 ]]; then
    appapk=$(find "$dir/app/build/outputs/apk/debug" -name '*.apk' -print -quit)
    testapk=$(find "$dir/app/build/outputs/apk/androidTest/debug" -name '*.apk' -print -quit)
    if [[ -z "$appapk" || -z "$testapk" ]]; then rc=1
    else
      { adb install -r -t "$appapk" && adb install -r -t "$testapk"; } > "$out/$stage/install.log" 2>&1 || rc=$?
    fi
  fi
  if [[ "$rc" == 0 ]]; then
    adb shell am instrument -w -r -e class com.synthesis.VisualAuditCaptureTest -e visualStage "$stage" \
      com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner > "$out/$stage/instrumentation.log" 2>&1 || rc=$?
    tr -d '\r' < "$out/$stage/instrumentation.log" > "$out/$stage/instrumentation-unix.log"
    grep -Eq '^OK \([1-9][0-9]* tests?\)$' "$out/$stage/instrumentation-unix.log" || rc=1
    grep -E '^OK |^FAILURES|^Tests run:|^INSTRUMENTATION_STATUS: (test|stack)=' "$out/$stage/instrumentation-unix.log" | tail -n 40 || true
    loc="/sdcard/Android/data/com.syntesys.debug/files/visual-audit/$stage"
    adb pull "$loc/." "$out/$stage/" > "$out/$stage/adb-pull.log" 2>&1 || rc=1
  fi
  printf '%s\n' "$rc" > "$out/$stage/exit-code.txt"
  return "$rc"
}

phase before "$RUNNER_TEMP/visual-before" || echo "::warning::Baseline failed one or more instrumented checks; consult the preserved report."
adb uninstall com.syntesys.debug.test || true
adb uninstall com.syntesys.debug || true
phase after "$GITHUB_WORKSPACE"
test -s "$out/after/home-cosmology-before-tap.png"
test -s "$out/after/home-hit-test.txt"
