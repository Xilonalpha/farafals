package com.synthesis.domain.model.exoplanet

/**
 * Filter and astrophysical screening criteria for periodic background TESS survey scanning.
 */
data class TessSurveyCriteria(
    val maxTmag: Double = 12.0,           // Host star T-magnitude brightness cutoff (fainter = noisier)
    val minSnr: Double = 7.1,             // Signal-to-noise ratio threshold (NASA 7.1 sigma benchmark)
    val minDepthPpm: Double = 400.0,      // Minimum transit depth in parts per million
    val dwarfStarsOnly: Boolean = true,   // Prioritize dwarf stars (Rs <= 1.3 R_sun) where transits are pronounced
    val unvettedNonToiPreferred: Boolean = true, // Focus on unvetted / uncatalogued targets
    val scanBatchSize: Int = 6            // Number of star targets evaluated per WorkManager execution cycle
) {
    fun isValid(): Boolean = maxTmag.isFinite() && minSnr.isFinite() && minSnr > 0.0 &&
        minDepthPpm.isFinite() && minDepthPpm > 0.0 && minDepthPpm < 1_000_000.0 &&
        scanBatchSize in 1..200
}

/** Expected exposure for random orbital phase, not measured coverage. */
internal fun expectedTransitHours(periodDays: Double, durationHours: Double): Double? {
    if (!periodDays.isFinite() || periodDays <= 0.0 || !durationHours.isFinite() || durationHours <= 0.0) return null
    val dutyCycle = durationHours / 24.0 / periodDays
    if (!dutyCycle.isFinite() || dutyCycle >= 1.0) return null
    return (27.4 * 24.0 * dutyCycle).takeIf { it.isFinite() && it > 0.0 }
}

/**
 * Potential transit candidate discovered by the autonomous background survey.
 */
data class TessSurveyDiscovery(
    val ticId: String,
    val starName: String,
    val depthPpm: Double,
    val depthMagnitudeDelta: Double,
    val orbitalPeriodDays: Double,
    val derivedRadiusEarth: Double,
    val snr: Double,
    val hostStarTmag: Double,
    val hostStarRadiusSun: Double,
    val transitDurationHours: Double,
    val verdictLabel: String,
    val scientificRationale: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Telemetry and status of the background WorkManager survey worker.
 */
data class TessSurveyScoutStatus(
    val isPeriodicEnabled: Boolean?,
    val lastRunTimestampMs: Long,
    val lastRunStatus: String,
    val totalStarsEvaluated: Int,
    val discoveriesCount: Int,
    val lastDiscoveredTic: String?,
    val immediateRunStatus: String = "IDLE"
) {
    fun formatLastRunAt(nowMs: Long = System.currentTimeMillis()): String {
        if (lastRunTimestampMs <= 0L) return when(isPeriodicEnabled) { true -> "Programat (Așteptare ciclu)"; false -> "Neexecutat"; null -> "STARE NECONFIRMATĂ" }
        val diffSec = (nowMs - lastRunTimestampMs) / 1000L
        val utcFormatted = java.text.SimpleDateFormat("dd MMM, HH:mm 'UTC'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date(lastRunTimestampMs))
        return when {
            lastRunTimestampMs > nowMs -> "Timestamp viitor ($utcFormatted)"
            diffSec < 60L -> "Chiar acum"
            diffSec < 3600L -> "${diffSec / 60L}m în urmă"
            diffSec < 86400L -> "${diffSec / 3600L}h în urmă"
            else -> utcFormatted
        }
    }

    val formattedLastRun: String
        get() = formatLastRunAt()
}
