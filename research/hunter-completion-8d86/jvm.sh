# Source from repository root after research/hunter-replay-741/run.sh.
set -euo pipefail
D=research/hunter-replay-741
N=research/hunter-completion-8d86
work=${1:?previous replay directory}
out=${2:?extension directory}
mkdir -p "$out"
cp="$work/java:$K/kotlin-stdlib.jar:$K/kotlinx-coroutines-core-jvm.jar:$work/engine.jar"
for name in gson-2.11.0.jar okhttp-4.12.0.jar okio-jvm-3.6.0.jar javax.inject-1.jar retrofit-2.11.0.jar json-20240303.jar; do
    jar=$(find "$MODULES" -name "$name" -print -quit)
    test -f "$jar"
    cp="$cp:$jar"
done
java="$JAVA_HOME/bin/java"
compile() {
    "$java" -Xmx1900m -cp "$K/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
        -no-stdlib -no-reflect -jvm-target 17 -classpath "$cp" -Xfriend-paths="$work/engine.jar" "$@"
}
