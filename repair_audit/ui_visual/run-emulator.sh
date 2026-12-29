#!/usr/bin/env bash
# Real emulator screen captures; pull while APK is still installed.
set -euo pipefail
out="$PWD/repair_audit/ui_visual/evidence"
mkdir -p "$out"
# Provision first at the native viewport, then resize while Settings owns focus.
adb logcat -d -b events -s am_anr:I am_crash:I > "$out/boot-events.log"
bash "$GITHUB_WORKSPACE/repair_audit/ui_visual/test-preflight-emulator-home.sh" > "$out/preflight-host-test.log" 2>&1
python3 "$GITHUB_WORKSPACE/repair_audit/ui_visual/test-pull-visual-evidence.py" > "$out/pull-visual-host-test.log" 2>&1
bash "$GITHUB_WORKSPACE/repair_audit/ui_visual/preflight-emulator-home.sh" "$out/preflight-native"
adb shell am start -W -a android.settings.SETTINGS > "$out/resize-owner.txt"
tr -d '\r' < "$out/resize-owner.txt" | grep -Fxq 'Status: ok'
height=800
if [[ "$AUDIT_WIDTH" -ge 600 ]]; then height=960; fi
adb shell wm density 160
export AUDIT_LAYOUT="${AUDIT_LAYOUT:-portrait}"
# A user_rotation setting alone did not rotate some AVDs. Set the actual
# viewport shape; this tests layout, not physical sensor/rotation behavior.
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
if [[ "$AUDIT_LAYOUT" == landscape ]]; then
  adb shell wm size "${height}x${AUDIT_WIDTH}"
else
  adb shell wm size "${AUDIT_WIDTH}x${height}"
fi
adb shell settings put system font_scale "$AUDIT_FONT"
# Verify actual HOME again at the configured viewport, before either tested APK.
bash "$GITHUB_WORKSPACE/repair_audit/ui_visual/preflight-emulator-home.sh" "$out/preflight"
adb logcat -d -b events -s am_anr:I am_crash:I > "$out/preflight-events.log"
preflight_anr=0
if grep -Eq 'am_anr|am_crash' "$out/boot-events.log" "$out/preflight-events.log"; then
  echo 'System ANR/crash during emulator boot or preflight; job must fail even if routes can run' >&2
  preflight_anr=1
fi
{ adb shell wm size; adb shell wm density; adb shell settings get system user_rotation; adb shell dumpsys window displays | grep -m 5 -Ei "rotation|displayinfo" || true; adb shell settings get system font_scale; adb shell getprop dalvik.vm.heapgrowthlimit; adb shell getprop dalvik.vm.heapsize; df -h "$HOME"; } > "$out/device.txt"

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
    local class="com.synthesis.VisualAuditCaptureTest"
    local test_file="$dir/app/src/androidTest/java/com/synthesis/VisualAuditCaptureTest.kt"
    local rc_one method route_deadline expected=36 photo=0
    local emulator_api
    emulator_api="$(adb shell -n getprop ro.build.version.sdk </dev/null | tr -d '\r\n')"
    if [[ "${AUDIT_LOCALE:-en}" == ro && "$AUDIT_FONT" == 2.0 ]] ||
       [[ "$emulator_api" == 36 && "$AUDIT_WIDTH" == 412 && "$AUDIT_FONT" == 1.0 ]] ||
       [[ "$emulator_api" =~ ^(30|31|32|33)$ ]] ||
       [[ "$emulator_api" == 34 && "$AUDIT_WIDTH" == 320 && "$AUDIT_FONT" == 2.0 && "$AUDIT_LAYOUT" == portrait ]]; then
      photo=1
      expected=37
    fi
    : > "$out/$stage/test-verdicts.tsv"
    loc="files/visual-audit/$stage"
    local transfer_ok=0
    : > "$out/$stage/adb-pull.log"
    while IFS= read -r method; do
      # Real taps and captures are isolated to one Android process per route.
      adb shell -n am force-stop com.syntesys.debug </dev/null
      rc_one=0
      route_deadline=100
      if [[ "$method" == livePhotometryOfficialWasp12 ]]; then route_deadline=115; fi
      adb logcat -d -b events -s am_anr:I am_crash:I > "$out/$stage/events-before-${method}.log" </dev/null
      # An inter-route system ANR is still a phase failure, even if it cannot be assigned to a route.
      if grep -Eq 'am_anr|am_crash' "$out/$stage/events-before-${method}.log"; then rc=1; fi
      if [[ "$method" == deepHuntEntry || "$method" == catalog_ar_sky_camera || "$method" == cameraFramesFromEmulator ]]; then
        # Preserve event evidence before the existing camera-specific log reset.
        adb logcat -c </dev/null
      fi
      timeout --signal=TERM --kill-after=10s "${route_deadline}s" adb shell -n am instrument -w -r -e class "${class}#${method}" -e visualStage "$stage" -e visualLayout "$AUDIT_LAYOUT" -e visualFont "$AUDIT_FONT" -e visualLocale "${AUDIT_LOCALE:-en}" \
        com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner \
        > "$out/$stage/route-${method}.log" 2>&1 </dev/null || rc_one=$?
      if [[ "$rc_one" == 124 || "$rc_one" == 137 ]]; then
        printf '\nRoute exceeded the %s-second host deadline; no passing verdict.\n' "$route_deadline" >> "$out/$stage/route-${method}.log"
        adb shell -n am force-stop com.syntesys.debug.test </dev/null || true
        adb shell -n am force-stop com.syntesys.debug </dev/null || true
      fi
      if [[ "$rc_one" == 0 ]] && ! tr -d '\r' < "$out/$stage/route-${method}.log" | grep -Eq '^OK \(1 test\)$'; then rc_one=1; fi
      adb logcat -d -b events -s am_anr:I am_crash:I > "$out/$stage/events-after-${method}.log" </dev/null
      # Compare complete event lines (timestamp and process included) so earlier
      # failed routes remain failed without misattributing them to later routes.
      LC_ALL=C comm -13 <(LC_ALL=C sort "$out/$stage/events-before-${method}.log") \
        <(LC_ALL=C sort "$out/$stage/events-after-${method}.log") > "$out/$stage/events-new-${method}.log"
      if grep -Eq 'am_anr|am_crash' "$out/$stage/events-new-${method}.log"; then rc_one=1; fi
      if [[ "$method" == deepHuntEntry || "$method" == catalog_ar_sky_camera || "$method" == cameraFramesFromEmulator ]]; then
        adb logcat -d -s VisualAuditMemory:I AndroidRuntime:E art:W CameraService:I CameraManagerGlobal:I CameraDevice-JV-0:V Camera3-Device:I CameraProviderManager:I ArSkyCamera2:D \
          > "$out/$stage/diagnostic-${method}.log" 2>&1 </dev/null || true
# Only logs from this disposable emulator, never external diagnostics.
        if [[ "$method" == cameraFramesFromEmulator ]]; then adb shell -n dumpsys media.camera > "$out/$stage/camera-service-dump.txt" </dev/null || true; fi
        grep -m 18 -Ei 'VisualAuditMemory|OutOfMemoryError|CameraDevice|ArSkyCamera2' "$out/$stage/diagnostic-${method}.log" || true
      fi
      if [[ "$method" == cameraFramesFromEmulator ]]; then
        for perm in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION CAMERA; do
          adb shell -n pm revoke com.syntesys.debug android.permission."$perm" </dev/null || rc_one=1
        done
      fi
      printf '%s\t%s\n' "$method" "$rc_one" >> "$out/$stage/test-verdicts.tsv"
      # Transfer the complete verified inventory incrementally while the device is
      # alive. A later successful checkpoint may recover earlier transfer errors;
      # an incomplete last checkpoint must never pass the viewport check.
      printf 'Screenshot checkpoint after %s\n' "$method" >> "$out/$stage/adb-pull.log"
      if python3 "$GITHUB_WORKSPACE/repair_audit/ui_visual/pull-visual-evidence.py" \
          "$loc" "$out/$stage" "$out/$stage/screenshot-sha256.txt" >> "$out/$stage/adb-pull.log" 2>&1; then
        transfer_ok=1
      else
        transfer_ok=0
      fi
      if [[ "$rc_one" != 0 ]]; then
        # Preserve evidence when a system modal covers the app; do not dismiss it or pass the route.
        { adb shell -n dumpsys activity lastanr; adb shell -n dumpsys window windows |
            grep -Ei 'mCurrentFocus|mFocusedApp|Application Not Responding|Application Error' || true;
          adb logcat -d -b events -s am_anr:I am_crash:I; } \
          > "$out/$stage/failure-system-${method}.log" 2>&1 </dev/null || true
        adb logcat -d -s VisualAuditMemory:I VisualAuditRoute:I AndroidRuntime:E art:W > "$out/$stage/failure-runtime-${method}.log" 2>&1 </dev/null || true
        rc=1
        grep -E 'VisualAuditMemory.*startup|VisualAuditRoute' "$out/$stage/failure-runtime-${method}.log" | tail -n 8 || true
        printf '\n::group::%s/%s (exit %s)\n' "$stage" "$method" "$rc_one"
        awk '/stack=|^[[:space:]]+at |Caused by:|FAILURES|Tests run:|Unable to find|INSTRUMENTATION_FAILED|Route exceeded the/ {
          print; if (++matched == 48) exit
        }' "$out/$stage/route-${method}.log"
        printf '::endgroup::\n'
      fi
    done < <(sed -nE 's/^ *(@Test *)?fun ([A-Za-z0-9_]+)\(.*/\2/p' "$test_file" | grep -E '^catalog_|^physicalTapCosmologyFromRawScrollAndCheckBounds$|^terraAndItsNewExplorers$|^huntAndOfficialImport$|^applicationDialogsAndForms$|^supportedLanguagePickerAndHome$|^archives$|^advancedMenuAndJwstEntry$|^deepHuntEntry$|^cameraFramesFromEmulator$|^investigationRoutesWithLocalRoomFixture$|^proPaywallFromHomeWithoutPurchase$|^physicalAdvancedCatalogSelection$|^advancedCatalogPartition[012]$|^deepHuntEveryTab$|^xilonTargetPanes$'
      if [[ "$photo" == 1 ]]; then printf '%s\n' livePhotometryOfficialWasp12; fi
    )
    adb logcat -d -b events -s am_anr:I am_crash:I > "$out/$stage/events-at-phase-end.log" </dev/null
    if grep -Eq 'am_anr|am_crash' "$out/$stage/events-at-phase-end.log"; then rc=1; fi
    [[ "$(wc -l < "$out/$stage/test-verdicts.tsv")" -eq "$expected" ]] || rc=1
    awk -F '\t' '$2 == 0 { ok++ } END { print ok+0 " of " NR " real touch screenshot routes passed" }' "$out/$stage/test-verdicts.tsv"
    # Only a final complete checkpoint counts; retry once if the last route
    # encountered a transient transport failure, without rerunning the route.
    if [[ "$transfer_ok" == 0 ]]; then
      printf 'Final screenshot checkpoint\n' >> "$out/$stage/adb-pull.log"
      if python3 "$GITHUB_WORKSPACE/repair_audit/ui_visual/pull-visual-evidence.py" \
          "$loc" "$out/$stage" "$out/$stage/screenshot-sha256.txt" >> "$out/$stage/adb-pull.log" 2>&1; then
        transfer_ok=1
      fi
    fi
    if [[ "$transfer_ok" == 0 ]]; then
      cat "$out/$stage/adb-pull.log"
      rc=1
    fi
    find "$out/$stage" -name '*.png' -printf '%f %s\n' | sort > "$out/$stage/screenshot-index.txt"
    wc -l "$out/$stage/screenshot-index.txt"
    if ! python3 "$GITHUB_WORKSPACE/repair_audit/ui_visual/verify-capture-viewport.py" \
        "$out/$stage" "$AUDIT_WIDTH" "$height" "$AUDIT_LAYOUT" "$AUDIT_FONT" \
        > "$out/$stage/viewport-verification.txt" 2>&1; then
      rc=1
    fi
    cat "$out/$stage/viewport-verification.txt"
  fi
  printf '%s\n' "$rc" > "$out/$stage/exit-code.txt"
  return "$rc"
}

phase before "$RUNNER_TEMP/visual-before" || echo "::warning::Baseline failed one or more instrumented checks; consult the preserved report."
adb logcat -d -b events -s am_anr:I am_crash:I > "$out/baseline-events-final.log"
# Preserve the immutable baseline result above, isolate candidate events rather than reattribute them.
# Default logcat -c does not necessarily include the events buffer. A verified
# API36 receipt showed the identical baseline GMS ANR in the after phase.
# Clear events explicitly ONLY at this recorded baseline/candidate boundary;
# fail closed if an ANR remains or occurs before the candidate starts.
adb logcat -c
adb logcat -b events -c
adb logcat -d -b events -s am_anr:I am_crash:I > "$out/candidate-boundary-events.log"
boundary_anr=0
if grep -Eq 'am_anr|am_crash' "$out/candidate-boundary-events.log"; then
  echo 'System ANR/crash at candidate boundary; job must fail even if routes can run' >&2
  boundary_anr=1
fi
adb uninstall com.syntesys.debug.test || true
adb uninstall com.syntesys.debug || true
phase after "$GITHUB_WORKSPACE"
test -s "$out/after/home-cosmology-before-tap.png"
test -s "$out/after/home-hit-test.txt"

# Keep all reachable screenshot evidence but never pass a boot/preflight ANR.
[[ "$preflight_anr" == 0 && "$boundary_anr" == 0 ]]
