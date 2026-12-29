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
        -e hunterExpanded true -e hunterExpandedStage prepare \
        com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner | \
        tee hunter-device-evidence/expanded-autonomous-instrumentation.txt
    grep -Fq 'OK (1 test)' hunter-device-evidence/expanded-autonomous-instrumentation.txt
    collect
    grep -Fq 'HUNTER_EXPANDED_PREPARED ' hunter-device-evidence/live-fit-and-stop.log
    grep -Fq 'HUNTER_EXPANDED_CURSOR_INTERRUPTED ' hunter-device-evidence/live-fit-and-stop.log
    adb shell am force-stop com.syntesys.debug
    if adb shell pidof com.syntesys.debug | grep -Eq '[0-9]'; then
        echo 'Expanded Hunter application process survived force-stop' >&2
        exit 1
    fi
    # App startup, not another START tap, must recover the same work session.
    adb shell am instrument -w -r -e class com.synthesis.HunterExpandedAutonomousAcceptanceTest \
        -e hunterExpanded true -e hunterExpandedStage resume \
        com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner | \
        tee hunter-device-evidence/expanded-autonomous-resume-instrumentation.txt
    grep -Fq 'OK (1 test)' hunter-device-evidence/expanded-autonomous-resume-instrumentation.txt
    collect
    grep -Fq 'HUNTER_EXPANDED_AUTO_RESUMED noStartTap=true ' hunter-device-evidence/live-fit-and-stop.log
    grep -Fq 'HUNTER_EXPANDED_PRECOMMIT_RECOVERED ' hunter-device-evidence/live-fit-and-stop.log
    grep -Fq 'HUNTER_EXPANDED_AUTONOMOUS_COMMITTED ' hunter-device-evidence/live-fit-and-stop.log
    adb exec-out run-as com.syntesys.debug cat no_backup/hunter-expanded-ci-ledger.json \
        > hunter-device-evidence/expanded-autonomous-ledger.json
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
ledger=json.loads((root/"expanded-autonomous-ledger.json").read_bytes())
assert ledger["scope"]=="CI_AUTONOMOUS_SAMPLE_NOT_CALIBRATION"
assert ledger["automaticRecoveryAfterReopen"] is True
prepared=set(ledger["preparedTics"])
complete=ledger["completeTics"]
assert len(prepared)>=3 and len(complete)==len(set(complete))
boundary=ledger["interruptedTic"]
assert boundary>max(prepared) and boundary in complete
# The worker logs actual target entry, not merely deduplicated receipts.
# A same-byte repeated precommit would otherwise be invisible to the ledger.
resumed_log=log.split("HUNTER_EXPANDED_CURSOR_INTERRUPTED tic="+str(boundary),1)[1]
begun=[int(t) for t in re.findall(r"HUNTER_TARGET_BEGIN campaign=NO_RECORDED_EVENTS pair=SOUTH_9_12 tic=(\d+)",resumed_log)]
assert len(set(begun))>=3 and all(t>boundary for t in begun), begun
assert prepared <= set(complete) and len({t for t in complete if t>boundary})>=3
rows={}
for item in ledger["records"]:
    original=item["raw"].encode("utf-8")
    assert hashlib.sha256(original).hexdigest()==item["sha256"]
    assert item["sha256"] not in rows
    row=json.loads(original)
    assert row["inputIdentity"]==d["inputIdentity"]
    assert row["campaign"]=="NO_RECORDED_EVENTS" and row["fapStatus"]=="UNAVAILABLE_NOT_ESTIMATED"
    rows[item["sha256"]]=row
assert sha in rows
commits=[x for x in rows.values() if x["event"]=="CURSOR_COMMITTED"]
assert len(commits)==len({x["tic"] for x in commits})
for row in commits:
    pre=rows[row["relatedPrecommitSha256"]]
    assert pre["event"]=="WORKER_RETURNED_PRECOMMIT"
    assert pre["tic"]==row["tic"] and pre["inputIdentity"]==row["inputIdentity"]
    # Commit receipt is a deterministic transition of the exact precommit.
    assert {**pre,"event":"CURSOR_COMMITTED","relatedPrecommitSha256":row["relatedPrecommitSha256"]}==row
assert set(complete)<={x["tic"] for x in commits}
recovered=[x for x in commits if x["tic"]==boundary]
assert len(recovered)==1 and recovered[0]["relatedPrecommitSha256"]==ledger["interruptedPrecommitSha256"]
print("EXPANDED_AUTONOMOUS_LEDGER_VERIFIED",len(complete),"fully scored distinct TICs",
      len(prepared),"pre-restart, one recovered precommit,",
      len([t for t in complete if t>boundary]),"new after reopen")
PY_VERIFY_EXPANDED
else
    grep -Fq 'MANUAL_STOP_CONFIRMED ' hunter-device-evidence/live-fit-and-stop.log
fi
grep -Fq 'LIVE_INDEX_CONNECTION_CUT ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'LIVE_INDEX_AUTOMATIC_RECOVERY ' hunter-device-evidence/live-fit-and-stop.log
grep -Fq 'RANGE_ACCEPTED product=INDEX_A ' hunter-device-evidence/live-fit-and-stop.log
