#!/usr/bin/env bash
# CI-only: ensure the configured emulator's home window accepts input before
# any app or instrumentation is installed. Preserve original ANR evidence.
set -euo pipefail
[[ $# == 1 ]] || { echo 'usage: preflight-emulator-home.sh evidence-dir' >&2; exit 2; }
out=$1
mkdir -p "$out"
adb_cmd=(adb -e)
shell() { timeout 30s "${adb_cmd[@]}" shell "$@" </dev/null; }
getprop() { shell getprop "$1" | tr -d '\r\n'; }
# Never restart a launcher on an attached physical device.
if [[ $(getprop ro.kernel.qemu) != 1 && $(getprop ro.boot.qemu) != 1 ]]; then
  echo 'Visual preflight requires an emulator' >&2; exit 1
fi
[[ $(getprop sys.boot_completed) == 1 ]] || { echo 'Emulator boot incomplete' >&2; exit 1; }
shell dumpsys activity lastanr > "$out/launcher-anr-before.txt"
shell dumpsys window windows > "$out/launcher-windows-before.txt"
# Boot completed does not imply setup has relinquished HOME.
home=''
for setup_attempt in {1..45}; do
  provisioned=$(shell settings get global device_provisioned | tr -d '\r\n')
  setup_done=$(shell settings --user current get secure user_setup_complete | tr -d '\r\n')
  resolved=$(shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -n 1)
  printf '%s\t%s\t%s\t%s\n' "$setup_attempt" "$provisioned" "$setup_done" "$resolved" >> "$out/provisioning.tsv"
  if [[ $provisioned == 1 && $setup_done == 1 && $resolved =~ ^[A-Za-z0-9_][A-Za-z0-9_.]*/[A-Za-z0-9_.]+$ ]]; then
    case "${resolved%%/*}" in
      com.google.android.googlesdksetup|com.google.android.setupwizard|com.android.provision) ;;
      *) home=$resolved; break;;
    esac
  fi
  sleep 2
done
[[ -n $home ]] || { shell dumpsys window displays > "$out/setup-displays.txt"; shell dumpsys activity lastanr > "$out/setup-anr.txt"; echo 'No provisioned, non-setup HOME component within deadline' >&2; exit 1; }
pkg=${home%%/*}
printf 'HOME=%s\n' "$home" > "$out/launcher-start.txt"
# API 35 Pixel Launcher can ANR during initial viewport changes, before
# SINTESYS is installed. Restart its actual resolved HOME once, *before*
# instrumentation; never dismiss an ANR or retry a route during tests.
if [[ $pkg == com.google.android.apps.nexuslauncher ]]; then
  shell am start -W -S -a android.intent.action.MAIN -c android.intent.category.HOME -n "$home" >> "$out/launcher-start.txt"
else
  shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$home" >> "$out/launcher-start.txt"
fi
tr -d '\r' < "$out/launcher-start.txt" | grep -Fxq 'Status: ok' || { cat "$out/launcher-start.txt"; exit 1; }
# Require two consecutive genuinely focused HOME windows, not a covered
# error modal or a merely reported successful ActivityManager command.
activity=${home#*/}
full_activity=$activity
if [[ $activity == .* ]]; then full_activity="$pkg$activity"; fi
stable=0
for attempt in {1..15}; do
  # DisplayContent owns mCurrentFocus on modern Android; the windows-only
  # dump omits it even when HOME is visible. Preserve both kinds of evidence.
  shell dumpsys window displays > "$out/launcher-displays-after.txt"
  focus=$(grep -m1 'mCurrentFocus=' "$out/launcher-displays-after.txt" || true)
  printf '%s\t%s\n' "$attempt" "$focus" >> "$out/launcher-focus.tsv"
  if [[ ( $focus == *"$home"* || $focus == *"$pkg/$full_activity"* ) && $focus != *'Application Not Responding'* && $focus != *'Application Error'* ]]; then
    stable=$((stable+1))
  else
    stable=0
  fi
  if [[ $stable -eq 2 ]]; then
    shell dumpsys window windows > "$out/launcher-windows-after.txt"
    shell dumpsys activity lastanr > "$out/launcher-anr-after.txt"
    printf 'HOME_READY\n' >> "$out/launcher-start.txt"
    exit 0
  fi
  sleep 2
done
shell dumpsys window windows > "$out/launcher-windows-after.txt"
shell dumpsys activity lastanr > "$out/launcher-anr-after.txt"
echo "No stable HOME window: $home" >&2
exit 1
