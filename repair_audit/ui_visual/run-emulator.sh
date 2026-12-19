#!/usr/bin/env bash
# Real emulator screen captures; each stage keeps its own raw runner verdict.
set -euo pipefail
out="$PWD/repair_audit/ui_visual/evidence"
mkdir -p "$out"
height=800
if [[ "$AUDIT_WIDTH" -ge 600 ]]; then height=960; fi
adb shell wm density 160
adb shell wm size "${AUDIT_WIDTH}x${height}"
adb shell settings put system font_scale "$AUDIT_FONT"
adb shell input keyevent 82
{ adb shell wm size; adb shell wm density; adb shell settings get system font_scale; } > "$out/device.txt"

phase() {
  local stage="$1" dir="$2" rc=0
  mkdir -p "$out/$stage"
  git -C "$dir" rev-parse HEAD > "$out/$stage/commit.txt"
  (cd "$dir"; bash ./gradlew :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.synthesis.VisualAuditCaptureTest \
    -Pandroid.testInstrumentationRunnerArguments.visualStage="$stage" --stacktrace) \
    > "$out/$stage/gradle.log" 2>&1 || rc=$?
  printf '%s\n' "$rc" > "$out/$stage/exit-code.txt"
  local loc="/sdcard/Android/data/com.syntesys.debug/files/visual-audit/$stage"
  adb pull "$loc/." "$out/$stage/" > "$out/$stage/adb-pull.log" 2>&1 || true
  if [[ -d "$dir/app/build/outputs/androidTest-results/connected" ]]; then
    cp -a "$dir/app/build/outputs/androidTest-results/connected" "$out/$stage/junit"
  fi
  tail -n 40 "$out/$stage/gradle.log"
  return "$rc"
}

# The baseline may reveal genuine defects. Preserve its failure and evidence, then capture the candidate.
phase before "$RUNNER_TEMP/visual-before" || echo "::warning::Baseline failed one or more instrumented checks; consult the preserved report."
adb uninstall com.syntesys.debug || true
adb uninstall com.syntesys.debug.test || true
phase after "$GITHUB_WORKSPACE"
test -s "$out/after/home-cosmology-before-tap.png"
test -s "$out/after/home-hit-test.txt"
