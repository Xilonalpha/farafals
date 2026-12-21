package com.synthesis.domain.model

import com.synthesis.engine.physics.AstrophysicsConstants

/** Orthogonal catalogue categories. None is a planet probability or new detection. */
data class ArchivePopulationFlags(
    val confirmed: Boolean,
    val unvetted: Boolean,
    val inHabitableZone: Boolean,
    val screeningFlag: String?
) {
    val hasScreeningFlag: Boolean get() = screeningFlag != null
}

/**
 * Use an explicit catalogue disposition, not a discovery name, source label or legacy
 * score. CP and KP remain TOI dispositions, not a claim of a matched PSCompPars row.
 * The strict one-day screen is observational morphology, not a statistically rare outlier.
 */
fun archivePopulationFlags(
    candidate: ExoplanetCandidate,
    applySingleStarHabitableZone: Boolean = !candidate.isCircumbinary
): ArchivePopulationFlags {
    val status = candidate.disposition
    val confirmed = status in setOf(TfopwgDisposition.CP, TfopwgDisposition.KP,
        TfopwgDisposition.CONFIRMED, TfopwgDisposition.CONFIRMED_BENCHMARK)
    val rejected = status == TfopwgDisposition.FP || status == TfopwgDisposition.FA
    val unvetted = status in setOf(TfopwgDisposition.PC, TfopwgDisposition.APC,
        TfopwgDisposition.CANDIDATE, TfopwgDisposition.KEPLER_KOI) || (status == TfopwgDisposition.UNKNOWN &&
        candidate.catalogSource in setOf(ExoplanetCatalogSource.UNVETTED_DISCOVERY,
            ExoplanetCatalogSource.PURE_TIC_CATALOG) && candidate.isUnvettedCandidate)
    val shortPeriod = !rejected && candidate.orbitalPeriodDays?.let {
        it.isFinite() && it > 0.0 && it < 1.0
    } == true
    val inHz = !rejected && applySingleStarHabitableZone &&
        AstrophysicsConstants.habitableZoneFluxStatus(
            candidate.insolationEarthFlux, candidate.stellarEffTempK
        ) == "IN_HZ"
    return ArchivePopulationFlags(confirmed,unvetted,inHz,
        if (shortPeriod) "Ultra-short catalog period (<1 d)" else null)
}

/**
 * Compute the app's two-parameter radius/Teq index, not standard ESI.
 * Teq is a catalog/model quantity, not a measured surface temperature.
 * No value is inferred from transit depth, estimated mass–radius relation,
 * an unprovenanced radius, or a stored/hardcoded similarity value.
 */
fun archiveRadiusTemperatureSimilarity(candidate: ExoplanetCandidate): Float? {
    if (candidate.disposition in setOf(TfopwgDisposition.FP, TfopwgDisposition.FA)) return null
    if (candidate.radiusProvenance !in setOf("CATALOG", "CATALOG_TRANSIT_RADIUS",
            "NASA_PSCOMPPARS", "MEASURED_TRANSIT", "LITERATURE_TRANSIT_MEASURED")) return null
    return AstrophysicsConstants.radiusEquilibriumSimilarity(
        candidate.planetRadiusEarth,candidate.equilibriumTempK
    )
}


private val archiveSearchSeparators = Regex("[\\s_-]+")

/** Match identifier formatting variants and the scientific method promised by the archive search UI. */
internal fun matchingArchiveSearch(query: String): (ExoplanetCandidate) -> Boolean {
    fun canonical(text: String): String =
        text.lowercase(java.util.Locale.ROOT).replace(archiveSearchSeparators, "")
    if (query.isBlank()) return { true }
    val needle = canonical(query)
    if (needle.isEmpty()) return { false }
    return { row ->
        listOfNotNull(row.candidateName, row.toiId, row.ticId, row.officialToiId, row.kicId, row.officialKoiId,
            row.starName, row.discoveryMethod).any { canonical(it).contains(needle) }
    }
}


private val catalogueChartRadiusProvenance = setOf(
    "CATALOG", "CATALOG_TRANSIT_RADIUS", "CATALOG_ARCHIVE",
    "NASA_PSCOMPPARS", "MEASURED_TRANSIT", "LITERATURE_TRANSIT_MEASURED"
)

/** Applies the historical scatter's radius eligibility without implying direct measurement. */
internal fun archiveChartRadius(candidate: ExoplanetCandidate): Double? = candidate.planetRadiusEarth
    ?.takeIf { candidate.radiusProvenance in catalogueChartRadiusProvenance && it.isFinite() && it > 0.0 }
