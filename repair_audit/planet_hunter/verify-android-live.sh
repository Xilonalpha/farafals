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
# Evidence of the actual emulator clock/security patch and host TLS path.
# Do not install CA certificates, disable hostname verification, or switch to HTTP.
adb shell date -u > hunter-device-evidence/device-utc.txt
adb shell getprop ro.build.version.security_patch > hunter-device-evidence/android-security-patch.txt
(adb shell ls -l /system/etc/security/cacerts/2c63f966.0 /apex/com.android.conscrypt/cacerts/2c63f966.0 > hunter-device-evidence/device-sslcom-root-presence.txt 2>&1) || true
(timeout 20 openssl s_client -connect archive.stsci.edu:443 -servername archive.stsci.edu \
    -verify_return_error -showcerts </dev/null > hunter-device-evidence/host-stsci-tls.txt 2>&1) || true
if [[ "${HUNTER_PROCESS_RESTART:-false}" == "true" ]]; then
    # connectedDebugAndroidTest may uninstall the instrumentation package on completion.
    # Install the exact built pair once; both invocations run in the same retained app data.
    bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --stacktrace
    app=app/build/outputs/apk/debug/app-debug.apk
    test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    test -f "$app" && test -f "$test_apk"
    sha256sum "$app" "$test_apk" > hunter-device-evidence/restart-apk-pair.sha256
    adb install -r -t "$app"
    adb install -r -t "$test_apk"
    adb shell pm list instrumentation | tee hunter-device-evidence/instrumentation-before-prepare.txt
    grep -Fq 'com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner (target=com.syntesys.debug)' \
        hunter-device-evidence/instrumentation-before-prepare.txt
    adb shell am instrument -w -r -e class com.synthesis.HunterRealFitsManualTest \
        -e hunterLive true -e hunterDropIndexA true -e hunterRestartStage prepare \
        com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner | \
        tee hunter-device-evidence/process-prepare-instrumentation.txt
    grep -Fq 'OK (1 test)' hunter-device-evidence/process-prepare-instrumentation.txt
else
    bash ./gradlew :app:connectedDebugAndroidTest --stacktrace \
        -Pandroid.testInstrumentationRunnerArguments.class=com.synthesis.HunterRealFitsManualTest \
        -Pandroid.testInstrumentationRunnerArguments.hunterLive=true \
        -Pandroid.testInstrumentationRunnerArguments.hunterDropIndexA=true
fi
collect
grep -Fq 'REAL_FITS_VERIFIED ' hunter-device-evidence/live-fit-and-stop.log
if [[ "${HUNTER_PROCESS_RESTART:-false}" == "true" ]]; then
    grep -Fq 'HUNTER_PROCESS_PREPARED ' hunter-device-evidence/live-fit-and-stop.log
    adb shell am force-stop com.syntesys.debug
    if adb shell pidof com.syntesys.debug | grep -Eq '[0-9]'; then
        echo 'Hunter application process survived force-stop' >&2
        exit 1
    fi
    adb shell pm list instrumentation | tee hunter-device-evidence/instrumentation-before-resume.txt
    grep -Fq 'com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner (target=com.syntesys.debug)' \
        hunter-device-evidence/instrumentation-before-resume.txt
    adb shell am instrument -w -r -e class com.synthesis.HunterRealFitsManualTest \
        -e hunterLive true -e hunterRestartStage resume \
        com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner |
        tee hunter-device-evidence/process-restart-instrumentation.txt
    grep -Fq 'OK (1 test)' hunter-device-evidence/process-restart-instrumentation.txt
    collect
    grep -Fq 'HUNTER_PROCESS_RESUMED sameSession=true ' hunter-device-evidence/live-fit-and-stop.log
    # Real expanded-roster campaign; no fixture ephemeris or mocked catalog.
    adb shell am force-stop com.syntesys.debug
    adb shell am instrument -w -r -e class com.synthesis.HunterExpandedAutonomousAcceptanceTest \
        -e hunterExpanded true com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner | \
        tee hunter-device-evidence/expanded-autonomous-instrumentation.txt
    grep -Fq 'OK (1 test)' hunter-device-evidence/expanded-autonomous-instrumentation.txt
    collect
    grep -Fq 'HUNTER_EXPANDED_AUTONOMOUS_COMMITTED ' hunter-device-evidence/live-fit-and-stop.log
    adb exec-out run-as com.syntesys.debug cat no_backup/hunter-expanded-ci-receipt.json \
        > hunter-device-evidence/expanded-autonomous-receipt.json
    python3 - <<'PY_VERIFY_EXPANDED'
import hashlib,json,pathlib,re
root=pathlib.Path("hunter-device-evidence")
raw=(root/"expanded-autonomous-receipt.json").read_bytes()
d=json.loads(raw)
sha=hashlib.sha256(raw).hexdigest()
log=(root/"live-fit-and-stop.log").read_text()
assert re.search(r"HUNTER_EXPANDED_AUTONOMOUS_COMMITTED .*receiptSha256="+sha+r" ",log)
assert d["campaign"]=="NO_RECORDED_EVENTS" and d["event"]=="CURSOR_COMMITTED"
assert d["fapStatus"]=="UNAVAILABLE_NOT_ESTIMATED"
print("EXPANDED_AUTONOMOUS_RECEIPT_VERIFIED",sha)
PY_VERIFY_EXPANDED
else
    grep -Fq 'MANUAL_STOP_CONFIRMED ' hunter-device-evidence/live-fit-and-stop.log
fi
grep -Fq 'LIVE_INDEX_CONNECTION_CUT ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'LIVE_INDEX_AUTOMATIC_RECOVERY ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'RANGE_ACCEPTED product=INDEX_A ' hunter-device-evidence/live-fit-and-stop.log
