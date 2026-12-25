#!/usr/bin/env bash
# Real archived fixture, not a discovery/worker run. Run on a connected emulator or handset.
set -euo pipefail
: "${1:?Provide absolute directory with the SHA-checked fixture files}"
root=$(realpath "$1")
repo=$(pwd)
evidence=${HUNTER_DUPLICATE_EVIDENCE_DIR:-$repo/hunter-device-evidence/known-duplicate}
mkdir -p "$evidence"
(cd "$root" && sha256sum -c "$repo/repair_audit/planet_hunter/known-duplicate-SHA256SUMS") | tee "$evidence/fixture-verification.txt"
if [[ ${HUNTER_DUPLICATE_PREBUILT:-false} != true ]]; then
    bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --stacktrace
    app=app/build/outputs/apk/debug/app-debug.apk
    testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    sha256sum "$app" "$testapk" > "$evidence/apk-pair.sha256"
    adb install -r -t "$app"
    adb install -r -t "$testapk"
fi
adb shell getprop ro.build.version.sdk > "$evidence/android-api.txt"
remote=no_backup/hunter-known-duplicate-test
# adb exec-in escapes each argument and does not propagate the remote exit status.
# Use the shell-v2 raw binary channel; one shell command preserves the intended redirection.
manifest=repair_audit/planet_hunter/known-duplicate-SHA256SUMS
adb shell -T "run-as com.syntesys.debug mkdir -p $remote"
adb shell -T "run-as com.syntesys.debug rm -f $remote/receipt.json $remote/native-vetting-receipt.json"
while read -r hash file; do
    [[ "$hash" =~ ^[0-9a-f]{64}$ && "$file" =~ ^[a-zA-Z0-9][a-zA-Z0-9._-]*$ && "$file" != SHA256SUMS && "$file" != receipt.json ]]
    adb shell -T "run-as com.syntesys.debug sh -c 'umask 077; cat > $remote/$file'" < "$root/$file"
done < "$manifest"
adb shell -T "run-as com.syntesys.debug sh -c 'umask 077; cat > $remote/SHA256SUMS'" < "$manifest"
manifest_expected=$(sha256sum "$manifest" | awk '{print $1}')
manifest_actual=$(adb shell -T "run-as com.syntesys.debug sha256sum $remote/SHA256SUMS" | awk '{print $1}')
test "$manifest_actual" = "$manifest_expected"
printf '%s\n' "$manifest_actual" > "$evidence/device-manifest.sha256"
adb shell -T "run-as com.syntesys.debug sh -c 'cd $remote && sha256sum -c SHA256SUMS'" | tee "$evidence/device-fixture-verification.txt"
adb shell am instrument -w -r -e class com.synthesis.HunterKnownDuplicateDeviceTest -e hunterKnownDuplicate true \
  com.syntesys.debug.test/androidx.test.runner.AndroidJUnitRunner | tee "$evidence/instrumentation.txt"
grep -Fq 'OK (1 test)' "$evidence/instrumentation.txt"
adb shell -T "run-as com.syntesys.debug cat $remote/receipt.json" > "$evidence/receipt.json"
sha256sum "$evidence/receipt.json" > "$evidence/receipt.sha256"
python3 - "$evidence/receipt.json" <<'PY'
import json,sys
r=json.load(open(sys.argv[1]))
assert r['scope']=='ANDROID_KNOWN_EVENT_REPLAY_NOT_WORKER_CAMPAIGN'
assert r['tic']==376981340 and r['catalogDisposition']=='TCE_REDETECTED' and r['manualAlertEligible'] is False
assert r['preflightNoRecordedEvents']=='OUT_OF_SCOPE' and r['bCovered']==r['bSupported']==5
assert len(r['tceMatches'])==3 and len(r['pixelAudits'])==2
assert r['counterpartPhotometry']=='NO_TESS_TARGET_NAME_PRODUCTS_IN_COMPLETED_LOOKUP'
print('ANDROID_KNOWN_EVENT_REPLAY_RECEIPT_VERIFIED')
PY

# Actual injected production vetting service, independent A/B known-event replay.
adb shell -T "run-as com.syntesys.debug cat $remote/native-vetting-receipt.json" > "$evidence/native-vetting-receipt.json"
sha256sum "$evidence/native-vetting-receipt.json" > "$evidence/native-vetting-receipt.sha256"
python3 - "$evidence/native-vetting-receipt.json" <<'PY_CHECK'
import json,sys
r=json.load(open(sys.argv[1]))
assert r['scope']=='ANDROID_REAL_A_ONLY_NATIVE_ECLIPSE_VETTING_REGRESSION_NOT_WORKER_ENDPOINT' and r['tic']==424865156
assert r['bCovered']==r['bSupported']==8 and r['bMorphologyStatus']=='B_ECLIPSE_WARNING_NOT_OVERRIDDEN'
assert r['physics']['status']=='CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION'
assert r['omittedSecondaryInput']['status']=='NO_POSITIVE_SECONDARY_MEASURED'
assert r['omittedSecondaryInput']['A_secondaryDepthPpm'] is None and r['crossTicMismatchedProductsRejected'] is True
assert len(r['spatial']['pixels'])==2 and all(p['status']=='NEAR_TARGET' for p in r['spatial']['pixels'])
assert r['fapStatus']=='UNAVAILABLE_NOT_ESTIMATED'
print('ANDROID_REAL_NATIVE_ECLIPSE_VETTING_RECEIPT_VERIFIED')
PY_CHECK
