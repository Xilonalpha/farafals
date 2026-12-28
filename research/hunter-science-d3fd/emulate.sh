#!/bin/bash
# Isolated ephemeral Android test VM, dedicated shell user. No existing devices.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
test "$GITHUB_REPOSITORY" = Xilonalpha/farafals
test "$GITHUB_REF" = refs/heads/research-hunter-replay-741a316
root=$PWD
work=$1
L=research/hunter-science-d3fd
cp "$L/dv.txt" "$work/dex"
while read -r tic sector sha path;do
    [[ "$tic" == 388104525 ]] || continue
    echo "$sha  $path"|sha256sum -c -
    base=$(basename "$path")
    cp "$path" "$work/dex/$base"
    tp=${base/_lc.fits/_tp.fits}
    hash=$(awk -v f="$tp" '$2==f{print $1}' "$L/PIXEL.txt")
    test "${#hash}" == 64
    curl --fail --silent --show-error --proto '=https' --proto-redir '=https' --location --max-redirs 3 \
        --max-time 132 --max-filesize 180000000 -o "$work/dex/$tp" "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F$tp"
    echo "$hash  $work/dex/$tp"|sha256sum -c -
    echo "$tic $sector $sha $base $hash" >>"$work/dex/public.txt"
done < research/hunter-completion-8d86/pairs.txt
cp "$L/ART_PREFIX.txt" "$work/dex"
cd "$work/dex"
# Bind the checkpoint to all prior scientific inputs and both native binaries.
# Only code.zip changes to add this cross-run continuation.
grep -v '  code.zip$' "$root/$L/ART_PREFIX.sha256" |sha256sum -c -
vendor=$(sha256sum vendor.so|cut -d' ' -f1)
circle=$(sha256sum circular.so|cut -d' ' -f1)
sha256sum * >manifest
cat manifest
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$PATH"
test -z "$(adb devices |awk 'NR>1 && NF{print $1}')"
image='system-images;android-30;google_apis;x86_64'
sdkmanager --install "$image" </dev/null >"$work/sdk.log" || { tail -c 1000 "$work/sdk.log";exit 1; }
export ANDROID_AVD_HOME="$work/avd"
mkdir "$ANDROID_AVD_HOME"
echo no|avdmanager create avd --name publicTess --package "$image" --device pixel
accel=off
if [[ -w /dev/kvm && -r /dev/kvm ]];then accel=on;else export ANDROID_I_WANT_MY_TCG=yes;fi
echo "Acceleration: $accel"
emulator -avd publicTess -port 5554 -accel "$accel" -no-window -no-audio -no-snapshot -no-boot-anim \
    -gpu swiftshader_indirect -memory 3072 -cores 2 >"$work/emulator.log" 2>&1 &
emupid=$!
trap 'kill "$emupid" 2>/dev/null || true' EXIT
vm=(adb -s emulator-5554)
for i in {1..155};do
    if ! kill -0 "$emupid";then tail -c 1300 "$work/emulator.log";exit 1;fi
    if [[ "$(timeout 5 "${vm[@]}" shell getprop sys.boot_completed 2>/dev/null|tr -d '\r')" == 1 ]];then break;fi
    sleep 3
done
test "$("${vm[@]}" shell getprop sys.boot_completed|tr -d '\r')" = 1 || { tail -c 1400 "$work/emulator.log";exit 1; }
"${vm[@]}" shell getprop ro.build.fingerprint
test "$("${vm[@]}" shell id -u|tr -d '\r')" = 2000
base=/data/local/tmp/hunter_public
"${vm[@]}" shell mkdir "$base"
"${vm[@]}" push . "$base/"
"${vm[@]}" shell "cd $base && chmod 444 * && sha256sum -c manifest"
timeout 1240 "${vm[@]}" shell "cd $base && CLASSPATH=$base/code.zip app_process -Xmx1000m /system/bin com.synthesis.engine.xilon.ArchiveArtKt $base/vendor.so $vendor $base/circular.so $circle" |tee "$work/readback"
grep -q '^ART_COMPLETE' "$work/readback"
