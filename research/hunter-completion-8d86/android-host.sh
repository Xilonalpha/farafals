#!/bin/bash
# Host JVM harness. No APK, no packaging, no field/network credentials.
source research/hunter-completion-8d86/jvm.sh
A=app/src/main/java/com/synthesis
W="$A/service/worker"
X="$A/engine/xilon"
t="$out/android"
mkdir -p "$t"
# Only UI/notification constants and the unrelated Xilon front-end are supplied by the test host.
cat >"$t/Ui.kt" <<'EOF'
package com.synthesis
class MainActivity: android.app.Activity()
object BuildConfig {
    const val DEBUG=false
    const val VERSION_NAME="PUBLIC_REPLAY_HOST"
    const val VERSION_CODE=-1
    const val APPLICATION_ID="com.synthesis.research.offline"
    const val SOURCE_GIT_HEAD=""
    const val SOURCE_GIT_STATE="HOST_ONLY"
}
object R { object string {
    val hunter_notification_channel:Int get()=error("UI forbidden")
    val hunter_notification_title:Int get()=error("UI forbidden")
    val hunter_notification_body:Int get()=error("UI forbidden")
    val hunter_foreground_channel:Int get()=error("UI forbidden")
    val hunter_foreground_title:Int get()=error("UI forbidden")
    val hunter_foreground_body:Int get()=error("UI forbidden")
    val hunter_foreground_stop:Int get()=error("UI forbidden")
}}
EOF
cat >"$t/Context.kt" <<'EOF'
package com.synthesis.ui.i18n
fun localizedAppContext(c:android.content.Context):android.content.Context = error("Notifications unavailable in public replay")
EOF
cat >"$t/Repository.kt" <<'EOF'
package com.synthesis.data.repository.xilon
import kotlin.math.abs
class XilonRepository {
    suspend fun fetchStarProperties(tic:String):Result<com.synthesis.domain.model.xilon.MastStarProperties> =
        throw java.io.IOException("No external TIC service on the host")
    companion object {
EOF
sed -n '/internal fun uniqueEventIndex(/,/^        }$/p' "$A/data/repository/xilon/XilonRepository.kt" >>"$t/Repository.kt"
echo '}}' >>"$t/Repository.kt"
# AndroidX class files from the local Gradle AAR transforms. No project build tasks.
transforms="${TRANSFORMS:?Gradle transforms required}"
android="${ANDROID_HOME:?SDK path required}/platforms/android-36/android.jar"
extra=$(python3 "$N/classpath.py" "$MODULES" "$transforms")
cp="$cp:$extra"
echo "$cp" >"$t/runtime"
cp="$cp:$android"
src=("$t"/*.kt "$A/AppBuildIdentity.kt" "$A/data/remote/api/ExoplanetArchiveApi.kt"
    "$X"/{RealVettingEngine,InternationalCatalogAudit,InternationalPageJournal}.kt
    "$W"/{AutonomousPlanetHunterSettings,AutonomousPlanetHunterWorker,PlanetHunterRunResume}.kt)
for f in "$W"/Hunter*.kt; do
    case "$f" in *HunterAlternativeCheckpoint.kt|*HunterResumableTransport.kt)continue;;esac
    src+=("$f")
done
sha256sum "${src[@]}" >"$t/inputs.sha256"
compile -d "$t/runner.jar" "${src[@]}"
