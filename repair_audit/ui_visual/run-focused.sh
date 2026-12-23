#!/usr/bin/env bash
# Focused replacement receipts; a failure stays a failure. No baseline is rerun.
set -euo pipefail
out="$PWD/repair_audit/ui_visual/focused-evidence"
mkdir -p "$out/after"
git rev-parse HEAD > "$out/after/commit.txt"
case "$AUDIT_ROUTE" in
  applicationDialogsAndForms|cameraFramesFromEmulator|investigationRoutesWithLocalRoomFixture|livePhotometryOfficialWasp12) ;;
  *) exit 2 ;;
esac
layout="${AUDIT_LAYOUT:-portrait}"
case "$AUDIT_ROUTE:$layout:$AUDIT_WIDTH:$AUDIT_LOCALE" in
  livePhotometryOfficialWasp12:landscape:360:ro) viewport="800x360" ;;
  livePhotometryOfficialWasp12:*) exit 2 ;;
  *:portrait:320:*|*:portrait:393:*) viewport="${AUDIT_WIDTH}x800" ;;
  *) exit 2 ;;
esac
case "$AUDIT_LOCALE" in en|ro) ;; *) exit 2 ;; esac
adb logcat -d -b events -s am_anr:I am_crash:I > "$out/boot-events.log"
bash "$GITHUB_WORKSPACE/repair_audit/ui_visual/test-preflight-emulator-home.sh" > "$out/preflight-host-test.log" 2>&1
bash "$GITHUB_WORKSPACE/repair_audit/ui_visual/preflight-emulator-home.sh" "$out/preflight-native"
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --stacktrace > "$out/gradle.log" 2>&1 || { tail -100 "$out/gradle.log"; exit 1; }
adb install -t "$(find app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -t "$(find app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
# Preserve boot and route ANRs. Resize while Android Settings owns the foreground, not while Pixel Launcher
# is recovering its home window. Do not dismiss or suppress any system dialog.
adb shell am start -W -a android.settings.SETTINGS > "$out/resize-owner.txt"
tr -d '\r' < "$out/resize-owner.txt" | grep -Fxq 'Status: ok'
adb shell wm density 160
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell wm size "$viewport"
adb shell settings put system font_scale 2.0
adb shell settings put secure show_ime_with_hard_keyboard 1
bash "$GITHUB_WORKSPACE/repair_audit/ui_visual/preflight-emulator-home.sh" "$out/preflight-configured"
adb logcat -d -b events -s am_anr:I am_crash:I > "$out/preflight-events.log"
if [[ "$AUDIT_ROUTE" == applicationDialogsAndForms ]]; then
  adb shell ime list -s | tr -d '\r' > "$out/enabled-ime.txt"
  ime=$(adb shell settings get secure default_input_method | tr -d '\r\n')
  [[ -n $ime && $ime != null ]] && grep -Fxq "$ime" "$out/enabled-ime.txt" || { echo 'No enabled default IME' >&2; exit 1; }
fi
{ adb shell wm size; adb shell wm density; adb shell settings get system font_scale; adb shell settings get secure default_input_method; } > "$out/device.txt"
rc=0
timeout --signal=TERM --kill-after=10s 120s adb shell -n am instrument -w -r \
  -e class "com.synthesis.VisualAuditCaptureTest#$AUDIT_ROUTE" -e visualFocused true \
  -e visualStage after -e visualLayout "$layout" -e visualFont 2.0 -e visualLocale "$AUDIT_LOCALE" \
  com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner > "$out/route.log" 2>&1 || rc=$?
adb shell dumpsys window windows > "$out/windows.log" || true
adb shell dumpsys input_method > "$out/input-method-after.log" || true
adb shell dumpsys activity lastanr > "$out/last-anr.log" || true
adb logcat -d -b events -s am_anr:I am_crash:I > "$out/events.log" || true
adb logcat -d -s ArSkyCamera2:D VisualAuditRoute:I AndroidRuntime:E > "$out/runtime.log" || true
if timeout 60s adb exec-out run-as com.syntesys.debug tar -C files/visual-audit/after -cf - . > "$out/after.tar" 2>> "$out/route.log" &&
    tar -tf "$out/after.tar" >/dev/null && tar -xf "$out/after.tar" -C "$out/after"; then
  rm "$out/after.tar"
else
  rc=1
fi
if ! python3 repair_audit/ui_visual/verify-capture-viewport.py \
    "$out/after" "$AUDIT_WIDTH" 800 "$layout" 2.0 > "$out/after/viewport-verification.txt" 2>&1; then
  rc=1
fi
cat "$out/after/viewport-verification.txt"
if ! tr -d '\r' < "$out/route.log" | grep -Eq '^OK \(1 test\)$'; then rc=1; fi
if grep -q 'am_anr\|am_crash' "$out/boot-events.log" "$out/preflight-events.log" "$out/events.log"; then rc=1; fi
printf '%s\t%s\n' "$AUDIT_ROUTE" "$rc" > "$out/after/test-verdicts.tsv"
tail -60 "$out/route.log"
exit "$rc"
