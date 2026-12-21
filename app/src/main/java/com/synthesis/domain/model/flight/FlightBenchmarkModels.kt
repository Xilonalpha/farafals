package com.synthesis.domain.model.flight

import java.util.Locale

/**
 * NASA Ground-Truth Reference Exoplanet definition for TRL 8/9 Flight Qualification.
 * Encapsulates peer-reviewed published physical and orbital parameters.
 */
data class ReferenceExoplanet(
    val name: String,
    val targetId: String, // e.g. "TIC 150428135" or "KOI-571"
    val hostStarName: String,
    val spectralType: String,
    val stellarMassSolar: Double,
    val stellarRadiusSolar: Double,
    val stellarTeffK: Double,
    val truePeriodDays: Double,
    val trueTransitDepthPpm: Double,
    val truePlanetRadiusEarth: Double,
    val trueSemiMajorAxisAu: Double,
    val trueEquilibriumTempK: Double,
    val discoveryMission: String, // "TESS", "Kepler", "Spitzer", "JWST"
    val peerReviewCitation: String, // e.g. "Gilbert et al. 2020, AJ 160, 116"
    val isHabitableZone: Boolean = false,
    val bondAlbedo: Double = 0.0
)

/**
 * Result of validating an individual reference planet against SYNTHESIS physical solver.
 */
data class BenchmarkValidationResult(
    val planet: ReferenceExoplanet,
    val derivedPeriodDays: Double,
    val derivedTransitDepthPpm: Double,
    val derivedPlanetRadiusEarth: Double,
    val derivedSemiMajorAxisAu: Double,
    val derivedEquilibriumTempK: Double,
    val periodErrorPercent: Double?,
    val depthErrorPercent: Double?,
    val radiusErrorPercent: Double,
    val semiMajorAxisErrorPercent: Double,
    val tempErrorPercent: Double,
    val maxErrorPercent: Double,
    val isFlightQualified: Boolean, // True if maxErrorPercent < BENCHMARK_MAX_ERROR_TOLERANCE_PERCENT && HZ matches
    val chiSquaredNu: Double,
    val bayesianConfidenceScore: Double, // Conventional 5%-tolerance deviation score exp(-chi2Nu/2), NOT a Bayesian posterior
    val statusMessage: String,
    val periodBenchmarkStatus: String = "INPUT_NOT_TESTED",
    val depthBenchmarkStatus: String = "INPUT_NOT_TESTED",
    val deviationScore: Double = bayesianConfidenceScore
) {
    fun formatSummary(): String {
        val pErrStr = periodErrorPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "INPUT_NOT_TESTED"
        return String.format(
            Locale.US,
            "%s [%s]: Max Error = %.2f%% (R_p err = %.2f%%, P err = %s) -> %s",
            planet.name,
            planet.discoveryMission,
            maxErrorPercent,
            radiusErrorPercent,
            pErrStr,
            if (isFlightQualified) "PASSED (BENCHMARK VALIDATED)" else "MARGINAL"
        )
    }
}

/**
 * Complete Astrophysics Solver Verification & Validation (V&V) Dossier.
 */
data class FlightReadinessDossier(
    val dossierId: String,
    val isoTimestamp: String,
    val trlLevelTarget: Int = 9,
    val assessedTrlLevel: Int,
    val totalBenchmarksCount: Int,
    val passedBenchmarksCount: Int,
    val qualificationRatePercent: Double,
    val averageErrorPercent: Double, // Mean of per-target maxErrorPercent (NOT statistical variance)
    val maxObservedErrorPercent: Double,
    val allLocalBenchmarksPassed: Boolean,
    val verificationHash: String,
    val benchmarkResults: List<BenchmarkValidationResult>,
    val systemEnvironment: FlightSystemEnvironment,
    val protocolCompliance: FlightProtocolCompliance,
    val maxErrorTolerancePercent: Double = BENCHMARK_MAX_ERROR_TOLERANCE_PERCENT
) {
    companion object {
        const val BENCHMARK_MAX_ERROR_TOLERANCE_PERCENT: Double = 8.0
    }
}

data class FlightSystemEnvironment(
    val osName: String = "Android OS",
    val architecture: String = "Kotlin / ART",
    val memoryFootprintMb: Long,
    val parallelCoresCount: Int,
    val faultToleranceActive: Boolean = false,
    val offlineAutonomyActive: Boolean = false
)

data class FlightProtocolCompliance(
    val nasaTfopSg1Compliant: Boolean = false,
    val ivoaVoTableCompliant: Boolean = false,
    val ivoaVoEventCompliant: Boolean = false,
    val aavsoEtdCompliant: Boolean = false,
    val nasaExoFopCtoiCompliant: Boolean = false,
    val schemasImplementedLocally: Boolean = false,
    val schemasValidatedLocally: Boolean = false,
    val schemasExternallyValidated: Boolean = false,
    val schemaValidationDetails: Map<String, String> = emptyMap()
)
