#!/bin/bash
source research/hunter-completion-8d86/jvm.sh
L=research/hunter-science-d3fd
t="$out/android"
b="$out/restart"
cp="$(cat "$t/runtime"):$t/runner.jar:$ANDROID_HOME/platforms/android-36/android.jar"
room=$(find "$MODULES/androidx.room" -name room-common-2.6.1.jar -print -quit)
test -f "$room"
cp="$room:$cp"
mkdir -p "$b"
if [[ "$3" == compile ]]; then
    python3 "$L/restart.py" "$b/Restart.kt"
    mkdir -p "$b/binding"
    echo "package androidx.work; public final class R { public static final class bool { public static int workmanager_test_configuration; } }" >"$b/R.java"
    "$JAVA_HOME/bin/javac" -d "$b/binding" "$b/R.java"
    cp="$b/binding:$cp"
    compile -Xfriend-paths="$work/engine.jar,$t/runner.jar" -d "$b/restart.jar" "$b/Restart.kt"
    exit
fi
case "$3" in 167549764|260371854|279090383|350843855|388104525) ;; *) exit 2 ;; esac
modes=(stop resume continuous)
if [[ "$3" == 388104525 ]]; then modes=(continuous);fi
for mode in "${modes[@]}"; do
    suffix=""
    if [[ "$mode" == continuous ]]; then suffix="-single";fi
    dir="$b/$3-$mode"
    code=0
    timeout 240s "$java" -Xmx2100m -Drobolectric.offline=true -Drobolectric.dependency.dir="$ROBO" \
      "-Dpair.mode=$mode" "-Dpair.persist=$b/$3$suffix" "-Dpair.out=$dir" "-Dpair.tic=$3" "-Dpair.lib=$work/libastropy_bls.so" \
      -cp "$b/restart.jar:$b/binding:$cp" org.junit.runner.JUnitCore com.synthesis.service.worker.Restart >"$dir.log" 2>&1 || code=$?
    if [[ "$mode" == stop ]]; then
        test "$code" == 73 && grep -q '^.*HALT_AFTER_JNI_A' "$dir.log" || exit 3
    else
        test "$code" == 0 && grep -q 'WORKMANAGER=SUCCEEDED' "$dir.log" || exit 4
    fi
done
