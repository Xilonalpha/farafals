package com.synthesis.service

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.synthesis.domain.model.flight.FlightReadinessDossier
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local Astrophysics Verification & Validation (V&V) Dossier Exporter.
 *
 * Exports deterministic benchmark comparison reports in JSON and Markdown formats
 * against published peer-reviewed exoplanet reference parameters.
 */
@Singleton
class FlightReadinessDossierExporter private constructor(private val cacheDirectory: () -> File) {
    @Inject constructor(@ApplicationContext context: Context) : this({ context.cacheDir })
    internal constructor(directory: File) : this({ directory })

    // SYN-398: Strict RFC 8259 JSON — NEVER serialize NaN/Infinity as non-standard tokens
    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .create()

    /**
     * Serializes the flight dossier into standard RFC 8259 JSON schema.
     * Validates finite numeric fields to prevent invalid NaN/Infinity serialization.
     */
    fun generateJsonDossier(dossier: FlightReadinessDossier): String {
        require(dossier.averageErrorPercent.isFinite() && dossier.maxObservedErrorPercent.isFinite()) {
            "FlightReadinessDossier contains non-finite aggregate metrics; refusing non-RFC JSON serialization."
        }
        val payload = exportPayload(dossier)
        payload.addProperty("localPayloadSha256",digestPayload(payload))
        return gson.toJson(payload)
    }

    private fun exportPayload(dossier: FlightReadinessDossier) =
        gson.toJsonTree(dossier).asJsonObject.apply {
            // The engine's legacy comparison digest is not a digest of this export.
            remove("verificationHash")
            add("exporter_build",gson.toJsonTree(com.synthesis.AppBuildIdentity.current.fields()))
            addProperty("reportScope","LOCAL_BENCHMARK_COMPARISON_ONLY_NOT_NASA_ESA_CERTIFICATION")
            addProperty("digestScope","COMPACT_JSON_PAYLOAD_WITHOUT_LOCAL_PAYLOAD_SHA256")
        }

    private fun digestPayload(payload: com.google.gson.JsonObject) =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(payload.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }

    /**
     * Generates a formal, human-readable Verification & Validation (V&V) Markdown report.
     */
    fun generateMarkdownDossier(dossier: FlightReadinessDossier): String {
        val tolStr = String.format(Locale.US, "%.1f", dossier.maxErrorTolerancePercent)
        val sb = StringBuilder()
        sb.appendLine("# ASTROPHYSICS SOLVER VERIFICATION & VALIDATION (V&V) REPORT")
        sb.appendLine("**Export software:** ${com.synthesis.AppBuildIdentity.current.label()}")
        sb.appendLine("Local benchmark comparison only. Not a NASA/ESA certification or operational readiness assessment.")
        sb.appendLine()
        sb.appendLine("**Dossier ID:** `${dossier.dossierId}`")
        sb.appendLine("**Timestamp:** `${dossier.isoTimestamp}`")
        sb.appendLine("**Benchmarks Passed:** `${dossier.passedBenchmarksCount}` / `${dossier.totalBenchmarksCount}`")
        // SYN-155: Use dossier.maxErrorTolerancePercent (8.0%) consistently instead of mismatched 1.2%
        sb.appendLine("**Validation Status:** ${if (dossier.allLocalBenchmarksPassed) "✅ **ALL BENCHMARKS WITHIN TOLERANCE (< $tolStr%)**" else "⚠️ **PARTIAL PASS (OUTSIDE TOLERANCE)**"}")
        // SYN-393: Full 64-character hex SHA-256 digest
        sb.appendLine("**Recomputed local JSON payload SHA-256:** `${digestPayload(exportPayload(dossier))}`")
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine("## 1. Executive Summary")
        sb.appendLine("- **Total Verification Benchmarks:** ${dossier.totalBenchmarksCount} published peer-reviewed reference exoplanets")
        sb.appendLine("- **Passed (Within Tolerance):** ${dossier.passedBenchmarksCount} / ${dossier.totalBenchmarksCount}")
        sb.appendLine("- **Validation Pass Rate:** ${String.format(Locale.US, "%.1f", dossier.qualificationRatePercent)}%")
        // SYN-396: Label accurately as mean of per-target maximum errors, NOT statistical variance
        sb.appendLine("- **Mean of Per-Target Maximum Errors:** ${String.format(Locale.US, "%.3f", dossier.averageErrorPercent)}% (threshold: < $tolStr%)")
        sb.appendLine("- **Maximum Observed Error:** ${String.format(Locale.US, "%.3f", dossier.maxObservedErrorPercent)}%")
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine("## 2. Reference Exoplanet Verification Matrix (V&V)")
        // SYN-397: Separate Reference True P (d) from Derived P (d) explicitly
        sb.appendLine("| Target | Mission | True R_p | Derived R_p | R_p Err % | True P (d) | Derived P (d) | a (AU) | T_eq (K) | Status |")
        sb.appendLine("| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |")

        dossier.benchmarkResults.forEach { res ->
            sb.appendLine(
                String.format(
                    Locale.US,
                    "| **%s** | %s | %.2f R⊕ | %.2f R⊕ | %.2f%% | %.4f | %.4f | %.4f | %.1f | %s |",
                    res.planet.name,
                    res.planet.discoveryMission,
                    res.planet.truePlanetRadiusEarth,
                    res.derivedPlanetRadiusEarth,
                    res.radiusErrorPercent,
                    res.planet.truePeriodDays,
                    res.derivedPeriodDays,
                    res.derivedSemiMajorAxisAu,
                    res.derivedEquilibriumTempK,
                    if (res.isFlightQualified) "✅ PASSED" else "⚠️ MARGINAL"
                )
            )
        }

        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine("## 3. Runtime Environment")
        sb.appendLine("- **Runtime OS:** `${dossier.systemEnvironment.osName}`")
        sb.appendLine("- **Execution Engine:** `${dossier.systemEnvironment.architecture}`")
        sb.appendLine("- **Active Memory Footprint:** `${dossier.systemEnvironment.memoryFootprintMb} MB`")
        sb.appendLine("- **Parallel Processing Cores:** `${dossier.systemEnvironment.parallelCoresCount} cores`")
        sb.appendLine("- **Fault Tolerance:** `${if (dossier.systemEnvironment.faultToleranceActive) "Enabled (Malformed Input Guard)" else "Disabled"}`")
        sb.appendLine("- **Offline Calculation Mode:** `${if (dossier.systemEnvironment.offlineAutonomyActive) "Supported (Local Physics Engine)" else "Online Only"}`")
        sb.appendLine()
        sb.appendLine("---")
        // SYN-399: Clearly separate local schema implementation from external schema validation
        val implLabel = if (dossier.protocolCompliance.schemasImplementedLocally) "Implemented locally" else "Not implemented"
        val extLabel = if (dossier.protocolCompliance.schemasExternallyValidated) "Externally validated" else "Unvalidated externally"
        sb.appendLine("## 4. Export Format Support ($implLabel / $extLabel)")
        sb.appendLine("- **NASA TFOPWG SG1 Export Schema:** ${if (dossier.protocolCompliance.nasaTfopSg1Compliant) "✅ Local structural checks passed" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **NASA ExoFOP CTOI Export Schema:** ${if (dossier.protocolCompliance.nasaExoFopCtoiCompliant) "✅ Local structural checks passed" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **IVOA VOTable XML v1.4 Export:** ${if (dossier.protocolCompliance.ivoaVoTableCompliant) "✅ Local structural checks passed" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **IVOA VOEvent v2.0 Export:** ${if (dossier.protocolCompliance.ivoaVoEventCompliant) "✅ Local structural checks passed" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **AAVSO ETD Photometry Export:** ${if (dossier.protocolCompliance.aavsoEtdCompliant) "✅ Local structural checks passed" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine("## 5. Validation Conclusion")
        if (dossier.allLocalBenchmarksPassed) {
            sb.appendLine("All ${dossier.totalBenchmarksCount} local physics benchmarks matched peer-reviewed reference parameters within tolerance (< $tolStr%; mean max error ${String.format(Locale.US, "%.3f", dossier.averageErrorPercent)}%). Note: This is an independent local software verification report, not an official NASA/ESA certification.")
        } else {
            sb.appendLine("${dossier.passedBenchmarksCount} of ${dossier.totalBenchmarksCount} benchmarks passed within tolerance (< $tolStr%; max error ${String.format(Locale.US, "%.3f", dossier.maxObservedErrorPercent)}%). Further calibration is required for failing targets.")
        }
        sb.appendLine("End of report.")
        return sb.toString()
    }

    /**
     * Saves the Markdown and JSON dossiers to the local app export directory.
     */
    suspend fun exportDossierFiles(dossier: FlightReadinessDossier): Pair<File, File> = withContext(Dispatchers.IO) {
        val exportDir = File(cacheDirectory(), "flight_reports").apply { mkdirs() }
        publishDossierPair(exportDir,dossier.dossierId,
            generateJsonDossier(dossier),generateMarkdownDossier(dossier))
    }
}

/** Publish an immutable report generation as one directory rename. Never overwrite another export. */
internal fun publishDossierPair(dir: File, id: String, json: String, markdown: String): Pair<File,File> {
    require(id.matches(Regex("[a-zA-Z0-9._-]{1,128}")) && id !in setOf(".",".."))
    check(dir.isDirectory || dir.mkdirs() || dir.isDirectory)
    val staging=java.nio.file.Files.createTempDirectory(dir.toPath(),".pending-").toFile()
    val destination=File(dir,"report-${java.util.UUID.randomUUID()}")
    try {
        fun write(name: String, text: String)=java.io.FileOutputStream(File(staging,name)).use {
            it.write(text.toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        write("$id.json",json)
        write("$id.md",markdown)
        java.nio.file.Files.move(staging.toPath(),destination.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        return File(destination,"$id.json") to File(destination,"$id.md")
    } finally { staging.deleteRecursively() }
}
