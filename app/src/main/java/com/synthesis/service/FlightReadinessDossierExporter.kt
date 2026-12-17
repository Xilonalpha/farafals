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
class FlightReadinessDossierExporter @Inject constructor(
    @ApplicationContext private val context: Context
) {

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
        return gson.toJson(dossier)
    }

    /**
     * Generates a formal, human-readable Verification & Validation (V&V) Markdown report.
     */
    fun generateMarkdownDossier(dossier: FlightReadinessDossier): String {
        val tolStr = String.format(Locale.US, "%.1f", dossier.maxErrorTolerancePercent)
        val sb = StringBuilder()
        sb.appendLine("# ASTROPHYSICS SOLVER VERIFICATION & VALIDATION (V&V) REPORT")
        sb.appendLine("**Dossier ID:** `${dossier.dossierId}`")
        sb.appendLine("**Timestamp:** `${dossier.isoTimestamp}`")
        sb.appendLine("**Benchmarks Passed:** `${dossier.passedBenchmarksCount}` / `${dossier.totalBenchmarksCount}`")
        // SYN-155: Use dossier.maxErrorTolerancePercent (8.0%) consistently instead of mismatched 1.2%
        sb.appendLine("**Validation Status:** ${if (dossier.isMissionCertified) "✅ **ALL BENCHMARKS WITHIN TOLERANCE (< $tolStr%)**" else "⚠️ **PARTIAL PASS (OUTSIDE TOLERANCE)**"}")
        // SYN-393: Full 64-character hex SHA-256 digest
        sb.appendLine("**Cryptographic SHA-256 (256-bit hex):** `${dossier.verificationHash}`")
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
        sb.appendLine("- **NASA TFOPWG SG1 Export Schema:** ${if (dossier.protocolCompliance.nasaTfopSg1Compliant) "✅ Validated" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **NASA ExoFOP CTOI Export Schema:** ${if (dossier.protocolCompliance.nasaExoFopCtoiCompliant) "✅ Validated" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **IVOA VOTable XML v1.4 Export:** ${if (dossier.protocolCompliance.ivoaVoTableCompliant) "✅ Validated" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **IVOA VOEvent v2.0 Export:** ${if (dossier.protocolCompliance.ivoaVoEventCompliant) "✅ Validated" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine("- **AAVSO ETD Photometry Export:** ${if (dossier.protocolCompliance.aavsoEtdCompliant) "✅ Validated" else "ℹ️ Local exporter (not externally validated)"}")
        sb.appendLine()
        sb.appendLine("---")
        sb.appendLine("## 5. Validation Conclusion")
        if (dossier.isMissionCertified) {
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
        val exportDir = File(context.cacheDir, "flight_reports").apply { mkdirs() }
        val jsonFile = File(exportDir, "${dossier.dossierId}.json")
        val mdFile = File(exportDir, "${dossier.dossierId}.md")

        jsonFile.writeText(generateJsonDossier(dossier))
        mdFile.writeText(generateMarkdownDossier(dossier))

        Pair(jsonFile, mdFile)
    }
}
