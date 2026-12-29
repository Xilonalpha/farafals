package com.synthesis.ui.screens

import com.synthesis.domain.model.ExoplanetCandidate
import java.util.Locale
import kotlin.math.sqrt

internal data class ArchiveRadiusPresentation(
    val valueEarth: Double?,
    val estimated: Boolean,
    val sourceLabel: String
) {
    val formattedValue: String
        get() = valueEarth?.let {
            (if (estimated) "~" else "") + String.format(Locale.US, "%.2f R⊕", it)
        } ?: "N/A"
}

/** Never relabel a depth- or mass-derived radius as an archive measurement. */
internal fun presentedArchiveRadius(candidate: ExoplanetCandidate): ArchiveRadiusPresentation {
    val retained = candidate.planetRadiusEarth?.takeIf { it.isFinite() && it > 0.0 }
    if (retained != null) {
        return when (candidate.radiusProvenance.trim().uppercase(Locale.ROOT)) {
            "DERIVED_FROM_CATALOG_DEPTH" -> ArchiveRadiusPresentation(retained, true, "Estimate from catalog depth and stellar radius")
            "ESTIMATED_MR_RELATION" -> ArchiveRadiusPresentation(retained, true, "Estimate from a mass–radius relation")
            "LITERATURE_TRANSIT_MEASURED", "MEASURED_TRANSIT" -> ArchiveRadiusPresentation(retained, false, "Transit radius reported in literature")
            "NASA_CALCULATED" -> ArchiveRadiusPresentation(retained, true, "Radius calculated by NASA")
            "NASA_PSCOMPPARS" -> ArchiveRadiusPresentation(retained, false, "NASA Planetary Systems Composite Parameters")
            "CATALOG_TRANSIT_RADIUS", "CATALOG_ARCHIVE", "CATALOG" ->
                ArchiveRadiusPresentation(retained, false, if (candidate.isLocalSnapshot) "Radius in archived record" else "Radius provided by catalog")
            else -> ArchiveRadiusPresentation(retained, false, "Radius origin not established")
        }
    }
    if (candidate.archiveTable != null)
        return ArchiveRadiusPresentation(null, false, "Radius unavailable")
    val depth = candidate.transitDepthPpm?.takeIf { it.isFinite() && it > 0.0 && it < 1_000_000.0 }
    val host = candidate.stellarRadiusSun?.takeIf { it.isFinite() && it > 0.0 }
    val estimate = if (depth != null && host != null) {
        (host * 109.076 * sqrt(depth / 1_000_000.0)).takeIf { it in 0.2..35.0 }
    } else null
    return if (estimate == null) ArchiveRadiusPresentation(null, false, "Radius unavailable")
    else ArchiveRadiusPresentation(estimate, true, "Estimate from catalog depth and stellar radius")
}
