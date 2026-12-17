package com.synthesis.engine.discovery

import com.synthesis.data.local.entity.ObservationEntity
import com.synthesis.domain.model.Discovery
import com.synthesis.domain.model.DiscoveryType
import com.synthesis.domain.model.Observation
import com.synthesis.domain.model.ObservationType
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Evidence-Driven Scientific Discovery Synthesizer (SYN-187..194).
 * - Groups observations into homogeneous (sourceId, observationType, unit) series.
 * - Uses robust descriptive scatter; measurement uncertainty is not a calibrated significance test.
 * - Explicitly labels modified Z-score > 3.5 as an exploratory descriptive screening threshold and heuristic scores
 *   (never claiming Bayesian confirmation, novelty from source count, or biomarker/exoplanet confirmation).
 */
@Singleton
class DiscoveryEngine @Inject constructor() {

    fun evaluateDiscoveries(observations: List<ObservationEntity>): List<String> {
        if (observations.size < 3) return emptyList()
        return observations
            .filter { it.entity.isNotBlank() && it.unit.isNotBlank() }
            .distinctBy { it.id }
            .groupBy { listOf(it.investigationId, it.sourceId, it.observationType, it.entity.trim(), it.unit.trim()) }
            .flatMap { (key, list) ->
                val (_, sourceId, obsType, target, unit) = key
                val values = list.map { it.value }.filter { it.isFinite() }
                if (values.size < 3) return@flatMap emptyList()
                val scores = robustScores(values)
                val outliers = scores.count { it > 3.5 }
                if (outliers > 0) {
                    val unitLabel = if (unit.isNotBlank()) " [$unit]" else ""
                    listOf("Screening explorator (|M| > 3.5) în $sourceId ($obsType, $target)$unitLabel: $outliers din ${values.size} observații necesită verificare independentă.")
                } else {
                    emptyList()
                }
            }
    }

    fun generateDiscoveries(investigationId: String, observations: List<Observation>): List<Discovery> {
        if (observations.size < 3) return emptyList()

        val discoveries = mutableListOf<Discovery>()
        val byDomain = observations.filter { it.investigationId == investigationId && it.entity.isNotBlank() && it.measurement.unit.isNotBlank() }.distinctBy { it.id }.groupBy { it.observationType }

        for ((domain, domainObs) in byDomain) {
            val significant = mutableListOf<Pair<Observation, Double>>()
            // SYN-187: Homogeneous series by (sourceId, unit) within domain
            val byHomogeneousSeries = domainObs.groupBy { Triple(it.sourceId, it.entity.trim(), it.measurement.unit.trim()) }

            for ((_, seriesObs) in byHomogeneousSeries) {
                val values = seriesObs.map { it.measurement.value }.filter { it.isFinite() }
                if (values.size < 3) continue
                val valid = seriesObs.filter { it.measurement.value.isFinite() }
                val scores = robustScores(values)
                for ((index, score) in scores.withIndex()) {
                    if (score > 3.5) significant.add(valid[index] to score)
                }
            }

            if (significant.isEmpty()) continue

            val maxZ = significant.maxOf { it.second }
            val distinctSources = significant.map { it.first.sourceName }.distinct()
            // SYN-190: Heuristic screening index in [0, 1], explicitly documented as non-probabilistic
            val screeningIndex = (1.0 - kotlin.math.exp(-maxZ / 3.0)).toFloat().coerceIn(0.1f, 0.99f)
            // SYN-191, SYN-192: Do not conflate source count with scientific novelty or outlier fraction with scientific impact
            val sourceDiversityIndex = 0.0f // Novelty cannot be determined without literature prior-art check
            val outlierFractionIndex = 0.0f // Scientific impact cannot be inferred solely from outlier fraction

            // SYN-194: Never auto-classify generic atmospheric anomalies as biomarkers or satellite anomalies as exoplanets
            val discoveryType = when (domain) {
                ObservationType.ASTRONOMICAL -> DiscoveryType.STATISTICAL_ANOMALY
                ObservationType.ATMOSPHERIC,
                ObservationType.SATELLITE,
                ObservationType.GEOLOGICAL,
                ObservationType.BIOLOGICAL,
                ObservationType.HISTORICAL -> DiscoveryType.STATISTICAL_ANOMALY
            }

            discoveries.add(
                Discovery(
                    investigationId = investigationId,
                    title = "Anomalie statistică ${domain.name} (max ${String.format(Locale.US, "%.1f", maxZ)} M descriptiv, ${significant.size} puncte)",
                    discoveryType = discoveryType,
                    patentabilityScore = 0.0f,
                    noveltyScore = sourceDiversityIndex,
                    confidenceScore = 0.0f // legacy numeric field: confidence not estimated,
                    impactScore = outlierFractionIndex,
                    estimatedValueUsd = 0.0,
                    description = "Screening descriptiv (prag explorator |M| > 3.5 fără corecție look-elsewhere, indice euristic=${String.format(Locale.US, "%.2f", screeningIndex)}, încredere statistică neestimată): " +
                        "${significant.size} observații din ${domainObs.size} în serii omogene sursă/obiect/unitate " +
                        "(surse: ${distinctSources.joinToString(", ")}; maxim = ${String.format(Locale.US, "%.2f", maxZ)} M). " +
                        "Nu reprezintă confirmare de biomarker/exoplanetă și nu estimează noutatea sau impactul științific fără verificare independentă."
                )
            )
        }

        return discoveries
    }
}

// Scale before subtraction to avoid overflow and underflow in extreme finite series.
internal fun robustScores(values: List<Double>): List<Double> {
    if (values.size < 3 || values.any { !it.isFinite() }) return emptyList()
    val scale = values.maxOf { abs(it) }
    if (scale == 0.0) return emptyList()
    val scaled = values.map { it / scale }
    fun median(xs: List<Double>): Double {
        val sorted = xs.sorted()
        val m = sorted.size / 2
        return if (sorted.size % 2 == 0) sorted[m-1] / 2 + sorted[m] / 2 else sorted[m]
    }
    val center = median(scaled)
    val deviations = scaled.map { abs(it - center) }
    val mad = median(deviations)
    if (mad <= 0.0) return emptyList()
    return deviations.map { (0.6745 * it / mad).let { score -> if (score.isFinite()) score else Double.NaN } }
}
