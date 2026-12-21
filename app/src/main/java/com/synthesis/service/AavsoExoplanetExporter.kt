package com.synthesis.service

import com.synthesis.domain.model.exoplanet.LiveObservationSession
import com.synthesis.domain.model.exoplanet.PhotometricTimeScale
import java.util.Locale

data class AavsoExoplanetMetadata(
    val software: String,
    val detectorType: String,
    val binning: String,
    val exposureSeconds: Double,
    val filter: String,
    val normalizedDifferentialFluxConfirmed: Boolean,
    val midpointTimesConfirmed: Boolean
)

/** Serializes supplied observations; does not certify their authenticity or submit them. */
object AavsoExoplanetExporter {
    fun generate(session: LiveObservationSession, metadata: AavsoExoplanetMetadata): String {
        require(session.isGroundSubmissionEligible) { "Observer-declared own ground provenance and site/instrument metadata required" }
        require(session.timeScale == PhotometricTimeScale.BJD_TDB) { "BJD_TDB timestamps required" }
        require(metadata.normalizedDifferentialFluxConfirmed && metadata.midpointTimesConfirmed)
        require(metadata.detectorType in setOf("CCD", "DSLR"))
        require(metadata.binning in setOf("1x1", "2x2", "3x3", "4x4"))
        require(metadata.exposureSeconds.isFinite() && metadata.exposureSeconds > 0)
        fun field(value: String): String {
            require(value.isNotBlank() && value.length <= 255 && value.all { it in ' '..'~' })
            return value.trim()
        }
        val points = session.dataPoints.sortedBy { it.bjdTime }
        require(points.size >= 2)
        require(points.all { it.bjdTime.isFinite() && it.bjdTime > 2400000 && it.relativeFlux.isFinite() && it.relativeFlux > 0 })
        val dates = points.map { String.format(Locale.US, "%.8f", it.bjdTime) }
        require(dates.distinct().size == dates.size) { "Duplicate observation epochs" }
        return buildString {
            appendLine("#TYPE=EXOPLANET")
            appendLine("#OBSCODE=${field(session.aavsoObserverCode)}")
            appendLine("#SOFTWARE=${field(metadata.software)}")
            appendLine("#DELIM=,")
            appendLine("#DATE_TYPE=BJD_TDB")
            appendLine("#OBSTYPE=${metadata.detectorType}")
            appendLine("#STAR_NAME=${field(session.hostStar)}")
            appendLine("#EXOPLANET_NAME=${field(session.candidateName)}")
            appendLine("#BINNING=${metadata.binning}")
            appendLine("#EXPOSURE_TIME=${metadata.exposureSeconds}")
            appendLine("#FILTER=${field(metadata.filter)}")
            appendLine("#DETREND_PARAMETERS=")
            appendLine("#MEASUREMENT_TYPE=Rnflux")
            points.forEachIndexed { index, point ->
                val flux = String.format(Locale.US, "%.6f", point.relativeFlux)
                require(flux.toDouble() > 0 && flux.length <= 12)
                val error = if (point.fluxError.isFinite() && point.fluxError > 0) {
                    String.format(Locale.US, "%.6f", point.fluxError).also { require(it.toDouble() > 0 && it.length <= 12) }
                } else {
                    require(point.fluxError.isNaN()) { "Invalid supplied flux uncertainty" }
                    "na"
                }
                appendLine("${dates[index]},$flux,$error")
            }
        }
    }
}
