#!/usr/bin/env bash
# Host-only contract tests for the CI preflight; no substitute for an emulator.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/bin"
cat > "$work/bin/adb" <<'MOCK'
#!/usr/bin/env bash
[[ "$1 $2" == '-e shell' ]] || exit 99
shift 2
case "$*" in
 'getprop ro.kernel.qemu') echo "${MOCK_QEMU:-1}";;
 'getprop ro.boot.qemu') echo 0;;
 'getprop sys.boot_completed') echo 1;;
 'dumpsys activity lastanr') echo 'ANR: Pixel Launcher';;
 'settings get global device_provisioned'|'settings --user current get secure user_setup_complete') echo "${MOCK_PROVISIONED:-1}";;
 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME')
   echo 'priority=0'
   if [[ ${MOCK_SETUP:-0} == 1 ]]; then echo 'com.google.android.googlesdksetup/.DefaultActivity'
   elif [[ ${MOCK_SETUP:-0} == transition ]]; then
     n=0; [[ ! -f $MOCK_COUNTER ]] || read -r n < "$MOCK_COUNTER"; n=$((n+1)); echo "$n" > "$MOCK_COUNTER"
     if [[ $n -le 2 ]]; then echo 'com.google.android.googlesdksetup/.DefaultActivity'; else echo 'com.google.android.apps.nexuslauncher/.NexusLauncherActivity'; fi
   else echo 'com.google.android.apps.nexuslauncher/.NexusLauncherActivity'; fi;;
 'am start -W -S -a android.intent.action.MAIN -c android.intent.category.HOME -n com.google.android.apps.nexuslauncher/.NexusLauncherActivity') printf '%s\r\n' "Status: ${MOCK_START:-ok}";;
 'dumpsys window windows') echo 'Window #7 Window{a587dc5 u0 com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}:';;
 'dumpsys window displays')
   if [[ ${MOCK_MISSING_FOCUS:-0} == 1 ]]; then echo "Display 0";
   elif [[ ${MOCK_BAD:-0} == 1 ]]; then echo 'mCurrentFocus=Window{123 u0 Application Not Responding: com.google.android.apps.nexuslauncher}';
   else echo 'mCurrentFocus=Window{123 u0 com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity}'; fi;;
 *) echo "unhandled: $*" >&2; exit 97;;
esac
MOCK
printf '#!/bin/sh\nexit 0\n' > "$work/bin/sleep"
chmod +x "$work/bin/adb" "$work/bin/sleep"
export PATH="$work/bin:$PATH"
bash "$here/preflight-emulator-home.sh" "$work/healthy"
grep -Fxq HOME_READY "$work/healthy/launcher-start.txt"
[[ $(wc -l < "$work/healthy/launcher-focus.tsv") == 2 ]]
MOCK_SETUP=transition MOCK_COUNTER="$work/resolve-count" bash "$here/preflight-emulator-home.sh" "$work/transition"
grep -Fxq HOME_READY "$work/transition/launcher-start.txt"
[[ $(wc -l < "$work/transition/provisioning.tsv") == 3 ]]
for scenario in blocked physical launch_failed missing_focus stuck_setup unprovisioned; do
  case $scenario in
    blocked) var=MOCK_BAD=1;;
    physical) var=MOCK_QEMU=0;;
    launch_failed) var=MOCK_START=timeout;;
    missing_focus) var=MOCK_MISSING_FOCUS=1;;
    stuck_setup) var=MOCK_SETUP=1;;
    unprovisioned) var=MOCK_PROVISIONED=0;;
  esac
  if env "$var" bash "$here/preflight-emulator-home.sh" "$work/$scenario"; then
    echo "Unexpected pass: $scenario" >&2; exit 1
  fi
  ! grep -Fxq HOME_READY "$work/$scenario/launcher-start.txt" 2>/dev/null
  printf 'PASS: %s rejected\n' "$scenario"
done
printf 'PASS: eight host preflight contract cases (mock ADB)\n'
