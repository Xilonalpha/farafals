#!/usr/bin/env bash
# Preserve machine-readable proof that the test executed, not just built or skipped.
set -euo pipefail
mkdir -p hunter-device-evidence
collect() {
    adb logcat -d -s 'HunterRealFitsAcceptance:I' 'HunterTransport:I' '*:S' > hunter-device-evidence/live-fit-and-stop.log || true
    adb shell getprop ro.build.version.sdk > hunter-device-evidence/android-api.txt || true
}
report_exit() {
    local rc=$?
    collect
    if (( rc != 0 )); then
        grep -E 'HUNTER_STATE |LIVE_INDEX_CONNECTION_CUT |LIVE_INDEX_AUTOMATIC_RECOVERY |REAL_FITS_VERIFIED ' \
            hunter-device-evidence/live-fit-and-stop.log | tail -n 40 || true
    fi
}
trap report_exit EXIT
adb logcat -c
if [[ "${HUNTER_PROCESS_RESTART:-false}" == "true" ]]; then
    restart_args=(-Pandroid.testInstrumentationRunnerArguments.hunterRestartStage=prepare)
else
    restart_args=()
fi
bash ./gradlew :app:connectedDebugAndroidTest --stacktrace \
    -Pandroid.testInstrumentationRunnerArguments.class=com.synthesis.HunterRealFitsManualTest \
    -Pandroid.testInstrumentationRunnerArguments.hunterLive=true \
    -Pandroid.testInstrumentationRunnerArguments.hunterDropIndexA=true "${restart_args[@]}"
collect
grep -Fq 'REAL_FITS_VERIFIED ' hunter-device-evidence/live-fit-and-stop.log
if [[ "${HUNTER_PROCESS_RESTART:-false}" == "true" ]]; then
    grep -Fq 'HUNTER_PROCESS_PREPARED ' hunter-device-evidence/live-fit-and-stop.log
    adb shell am force-stop com.syntesys.debug
    if adb shell pidof com.syntesys.debug | grep -Eq '[0-9]'; then
        echo 'Hunter application process survived force-stop' >&2
        exit 1
    fi
    adb shell am instrument -w -r -e class com.synthesis.HunterRealFitsManualTest \
        -e hunterLive true -e hunterRestartStage resume \
        com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner |
        tee hunter-device-evidence/process-restart-instrumentation.txt
    grep -Fq 'OK (1 test)' hunter-device-evidence/process-restart-instrumentation.txt
    collect
    grep -Fq 'HUNTER_PROCESS_RESUMED sameSession=true ' hunter-device-evidence/live-fit-and-stop.log
else
    grep -Fq 'MANUAL_STOP_CONFIRMED ' hunter-device-evidence/live-fit-and-stop.log
fi
grep -Fq 'LIVE_INDEX_CONNECTION_CUT ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'LIVE_INDEX_AUTOMATIC_RECOVERY ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'RANGE_ACCEPTED product=INDEX_A ' hunter-device-evidence/live-fit-and-stop.log
