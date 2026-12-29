plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin")
}

// Compute source identity from the actual checkout, never a caller-provided SHA.
// Providers track command output as a configuration input (including HEAD changes).
fun observedGit(vararg args: String): String? = runCatching {
    val result = providers.exec {
        workingDir(rootDir)
        commandLine(listOf("git") + args)
        isIgnoreExitValue = true
    }
    if (result.result.get().exitValue == 0) result.standardOutput.asText.get().trim() else null
}.getOrNull()

val observedHead = observedGit("rev-parse", "--verify", "HEAD")?.takeIf {
    it.matches(Regex("[0-9a-f]{40}"))
}
val observedTrackedStatus = observedGit("status", "--porcelain=v1", "--untracked-files=no")
val observedUntrackedInputs = observedGit("ls-files", "--others", "--exclude-standard", "--",
    "app", "gradle", "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
    "gradlew", "gradlew.bat", "buildSrc", "build-logic", "libs")
val claimedCiHead = providers.environmentVariable("GITHUB_SHA").orNull
val sourceState = when {
    observedHead == null || observedTrackedStatus == null || observedUntrackedInputs == null -> "UNKNOWN"
    claimedCiHead != null && claimedCiHead != observedHead -> "CI_HEAD_MISMATCH"
    observedTrackedStatus.isNotEmpty() || observedUntrackedInputs.isNotEmpty() -> "DIRTY"
    else -> "CLEAN"
}

android {
    bundle { language { enableSplit = false } }
    namespace = "com.synthesis"
    compileSdk = 36

    // Official release signing happens only after the external CI gate.
    // Reject Android Studio/AGP signing injection, even when passed via -P,
    // a Gradle properties file, or ORG_GRADLE_PROJECT_*.
    val injectedSigning = listOf(
        "store.file", "store.password", "key.alias", "key.password", "store.type",
        "v1-enabled", "v2-enabled", "v3-enabled", "v4-enabled"
    )
    require(injectedSigning.none { providers.gradleProperty("android.injected.signing.$it").isPresent } &&
        gradle.startParameter.projectProperties.keys.none { it.startsWith("android.injected.signing.") }) {
        "Gradle release signing is disabled. Use repair_audit/final_release/prepare-signed-aab.sh."
    }

    defaultConfig {
        applicationId = "com.syntesys"
        minSdk = 30
        targetSdk = 36
        versionCode = providers.gradleProperty("playVersionCode").orNull?.toInt() ?: 71
        versionName = "7.1"
        buildConfigField("String", "SOURCE_GIT_HEAD", "\"${observedHead ?: "UNKNOWN"}\"")
        buildConfigField("String", "SOURCE_GIT_STATE", "\"$sourceState\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = null
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                val explicitSdkDir = providers.environmentVariable("ROBOLECTRIC_DEPENDENCY_DIR").orNull
                val preCachedSdkDir = explicitSdkDir?.let { path -> file(path) }
                    ?: file("/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7")
                require(explicitSdkDir == null || preCachedSdkDir.isDirectory) {
                    "ROBOLECTRIC_DEPENDENCY_DIR must point to an existing SDK cache."
                }
                if (preCachedSdkDir.isDirectory) {
                    it.systemProperty("robolectric.offline", "true")
                    it.systemProperty("robolectric.dependency.dir", preCachedSdkDir.absolutePath)
                } else if (System.getenv("GITHUB_ACTIONS") == "true") {
                    // Robolectric resolves its pinned runtime outside Gradle repositories.
                    it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
                }
            }
        }
    }
}

secrets {
    propertiesFileName = ".env"
    defaultPropertiesFileName = ".env.example"
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // Host ComponentActivity for createComposeRule(); never included in release.
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:core:1.7.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // Hilt
    implementation("com.google.dagger:hilt-android:2.51.1")
    ksp("com.google.dagger:hilt-compiler:2.51.1")
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // WorkManager
    implementation("androidx.work:work-runtime-ktx:2.10.5")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    // Retrofit & OkHttp
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("org.apache.commons:commons-csv:1.10.0")
    testImplementation("org.json:json:20260719")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")

    // Google Play Billing (v8.3.0 required by Google Play Console)
    implementation("com.android.billingclient:billing:8.3.0")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:core:1.7.0")
}

// Preserve the full failing test cause in CI, not only the Gradle task exception.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
}
