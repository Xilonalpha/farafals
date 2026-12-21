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
bash ./gradlew :app:connectedDebugAndroidTest --stacktrace \
    -Pandroid.testInstrumentationRunnerArguments.class=com.synthesis.HunterRealFitsManualTest \
    -Pandroid.testInstrumentationRunnerArguments.hunterLive=true \
    -Pandroid.testInstrumentationRunnerArguments.hunterDropIndexA=true
collect
grep -Fq 'REAL_FITS_VERIFIED ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'MANUAL_STOP_CONFIRMED ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'LIVE_INDEX_CONNECTION_CUT ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'LIVE_INDEX_AUTOMATIC_RECOVERY ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'RANGE_ACCEPTED product=INDEX_A ' hunter-device-evidence/live-fit-and-stop.log
