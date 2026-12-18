# Dependency decisions for integration-rc123

Source of the original 14 warnings: [verification-reports artifact 17262569658](https://github.com/Xilonalpha/farafals/actions/runs/50380368707/artifacts/17262569658), commit `a22f27cb57ad05f0ca876feb544d70d8445a8587`, file `reports/lint-results-debug.xml`. ZIP SHA-256 `ac0a98cea8010c9c6499e53ebf0de5fad8c962081351baf1b051f6902370743b`. This was 13 GradleDependency and one wrapper warning, not 14 vulnerability reports.

| Exact lint item | Original | Lint suggestion | Candidate decision |
|---|---:|---:|---|
| Gradle wrapper | 8.11.1 | 8.14.9 | Keep 8.11.1, the documented default for AGP 8.10. |
| androidx.core:core-ktx | 1.13.1 | 1.20.0 | 1.15.0; 1.20.0 requires compile SDK 37 and AGP ≥9.1 according to its AAR metadata. |
| androidx.lifecycle:lifecycle-runtime-ktx | 2.8.4 | 2.11.1 | 2.8.7, latest patch in the existing line; avoid a coordinated state/saved-state migration without device evidence. |
| androidx.activity:activity-compose | 1.9.1 | 1.13.1 | 1.9.3, patch in the existing Compose/Activity line. |
| androidx.navigation:navigation-compose | 2.7.7 | 2.10.2 | 2.8.9; 2.10.2 needs compile SDK 37 and AGP ≥9.1. Verify app navigation and back stack. |
| androidx.hilt:hilt-navigation-compose | 1.2.0 | 1.4.0 | Keep; recent Hilt changes the navigation Compose integration and must be paired with the generator/work integration. |
| androidx.hilt:hilt-work | 1.2.0 | 1.4.0 | Keep the matched Hilt group; exercise the scheduled work paths before a coordinated migration. |
| androidx.hilt:hilt-compiler | 1.2.0 | 1.4.0 | Keep matched with Hilt Work, Dagger and KSP. |
| androidx.room:room-runtime | 2.6.1 | 2.8.5 | Keep; preserve tested database migration contract until device upgrade of persisted data is demonstrated. |
| androidx.room:room-ktx | 2.6.1 | 2.8.5 | Keep aligned with runtime. |
| androidx.room:room-compiler | 2.6.1 | 2.8.5 | Keep aligned with runtime; newer KSP-generated code requires review of schema history. |
| androidx.work:work-runtime-ktx | 2.9.1 | 2.12.0 | 2.10.5, SDK-36-compatible maintenance line; no claims about performance without device measurements. |
| androidx.datastore:datastore-preferences | 1.1.1 | 1.3.0 | 1.1.7, patch in current persistence line. |
| com.android.billingclient:billing | 8.3.0 | 9.2.1 | Keep; version 9 has a migration API and needs a Play billing sandbox test with the licensed products and signed configuration. |

Separate finding: the OSV direct-coordinate check flagged **test-only** `org.json:json:20240303` (GHSA-ghc9-756g-vrcv). Use patched `20260719`. Android platform JSON and this Maven test fixture are different implementations. This check is not a complete transitive SBOM or a security certification.

Toolchain caveat: Android's AGP 8.10.1/Gradle 8.11.1 combination supports compile/target 36. Kotlin 2.0.21 is outside JetBrains' fully-supported range for that AGP/Gradle pair even though the baseline built. A compiler change must be tested with Compose, Dagger/Hilt, KSP, Room migration and the production-equivalent scientific runner. Do not equate a successful release download or AAR metadata check with app compatibility.

References: [AGP 8.10](https://developer.android.com/build/releases/agp-8-10-0-release-notes), [Kotlin compatibility](https://kotlinlang.org/docs/gradle-configure-project.html), [Jetpack releases](https://developer.android.com/jetpack/androidx/versions), [Room](https://developer.android.com/jetpack/androidx/releases/room), [Navigation](https://developer.android.com/jetpack/androidx/releases/navigation), [Billing migration](https://developer.android.com/google/play/billing/migrate-gpblv9), [JSON-java vendor advisory](https://github.com/stleary/JSON-java/security/advisories/GHSA-ghc9-756g-vrcv).
