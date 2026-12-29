package com.synthesis.engine.hypothesis

import com.synthesis.data.repository.SynthesisRepository
import com.synthesis.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Impact IP Engine — internal heuristic prioritization index (SYN-180..186).
 * Explicitly separates heuristic internal triage scores from peer-reviewed novelty,
 * patentability, citation forecasts, or paradigm-shift claims.
 */
@Singleton
class ImpactIpEngine @Inject constructor(
    private val repository: SynthesisRepository
) {

    data class ImpactAssessment(
        val discoveryId: String,
        val title: String,
        val overallScore: Float, // 0.0 - 1.0 heuristic internal triage index
        val dimensions: List<ImpactDimension>,
        val patentPotential: PatentPotential,
        val publicationPotential: PublicationPotential,
        val paradigmShiftScore: Float,
        val recommendedActions: List<String>,
        val riskFactors: List<RiskFactor>,
        val methodologyNote: String = "INTERNAL_HEURISTIC_TRIAGE_ONLY: Scorurile sunt indici euristici interni de prioritizare, nu estimări juridice de brevetabilitate sau impact bibliometric. Câmpurile brevetabilitate, noutate juridică, densitate prior art, citări și schimbare de paradigmă sunt neevaluate; zero este doar marcaj numeric legacy."
    )

    data class ImpactDimension(
        val name: String,
        val score: Float,
        val weight: Float,
        val evidence: String
    )

    data class PatentPotential(
        val score: Float,
        val noveltyScore: Float,
        val utilityScore: Float,
        val nonObviousnessScore: Float,
        val priorArtDensity: Float,
        val recommendedPatentClass: String?
    )

    data class PublicationPotential(
        val score: Float,
        val journalImpactEstimate: String,
        val citationPotential: Float,
        val interdisciplinaryAppeal: Float,
        val reproducibilityScore: Float
    )

    data class RiskFactor(
        val description: String,
        val severity: Float, // 0.0 - 1.0
        val mitigable: Boolean
    )

    suspend fun assessDiscovery(
        investigationId: String,
        observations: List<Observation>,
        anomalies: List<Anomaly>,
        correlations: List<Correlation>,
        hypotheses: List<Hypothesis>
    ): ImpactAssessment = withContext(Dispatchers.Default) {

        val discoveryId = "impact_${investigationId.take(8)}_${System.currentTimeMillis()}"
        val title = generateDiscoveryTitle(observations, anomalies)

        val noveltyScore = calculateNovelty(observations, anomalies)
        val breadthScore = calculateCrossDomainBreadth(observations)
        val qualityScore = calculateDataQuality(observations)
        val anomalyScore = calculateAnomalyImpact(anomalies)
        val correlationScore = calculateCorrelationImpact(correlations)
        val reproducibilityScore = calculateReproducibility(observations)

        val dimensions = listOf(
            ImpactDimension("Exploratory Anomaly Signal", noveltyScore, 0.25f, "Heuristic signal index from anomaly magnitude & source diversity (not a prior-art novelty check)"),
            ImpactDimension("Cross-Domain Breadth", breadthScore, 0.20f, "Number of distinct scientific domains and sources inspected"),
            ImpactDimension("Data Completeness & Precision", qualityScore, 0.15f, "Unit-normalized relative precision, coordinates, and raw provenance completeness"),
            ImpactDimension("Anomaly Severity", anomalyScore, 0.15f, "Magnitude of detected deviations"),
            ImpactDimension("Correlation Strength", correlationScore, 0.15f, "Strength of exploratory cross-domain co-variation (causality not assumed)"),
            ImpactDimension("Reproducibility Metadata", reproducibilityScore, 0.10f, "Availability of public provenance, event timestamps, raw payload, and coordinates")
        )

        val overallScore = dimensions.sumOf { (it.score * it.weight).toDouble() }.toFloat().coerceIn(0f, 1f)

        val patentPotential = assessPatentPotential(observations, anomalies, correlations, noveltyScore)
        val publicationPotential = assessPublicationPotential(observations, correlations, overallScore)
        val paradigmShiftScore = 0f // legacy field; not assessed

        val recommendedActions = generateRecommendedActions(overallScore, patentPotential, publicationPotential, observations)
        val riskFactors = identifyRiskFactors(observations, anomalies, hypotheses)

        ImpactAssessment(
            discoveryId = discoveryId,
            title = title,
            overallScore = overallScore,
            dimensions = dimensions,
            patentPotential = patentPotential,
            publicationPotential = publicationPotential,
            paradigmShiftScore = paradigmShiftScore,
            recommendedActions = recommendedActions,
            riskFactors = riskFactors
        )
    }

    // SYN-180: AnomalyDetector emits scores on [0..100]; never infer scale from magnitude
    private fun normalizeScore(raw: Double): Float {
        if (!raw.isFinite() || raw !in 0.0..100.0) return 0f
        return (raw / 100.0).toFloat()
    }

    private fun generateDiscoveryTitle(observations: List<Observation>, anomalies: List<Anomaly>): String {
        val domains = observations.map { it.observationType.name }.distinct()
        val topAnomaly = anomalies.maxByOrNull { normalizeScore(it.anomalyScore) }
        val topScore = topAnomaly?.let { normalizeScore(it.anomalyScore) } ?: 0f
        return when {
            domains.size >= 4 && topScore > 0.8f ->
                "Multi-domain Exploratory Pattern Across ${domains.size} Scientific Fields"
            domains.contains(ObservationType.ASTRONOMICAL.name) && domains.contains(ObservationType.GEOLOGICAL.name) ->
                "Astro-Geophysical Co-occurrence Pattern (Requires Empirical Verification)"
            domains.contains(ObservationType.BIOLOGICAL.name) && domains.contains(ObservationType.ATMOSPHERIC.name) ->
                "Bio-Climatic Co-occurrence Pattern (Requires Empirical Verification)"
            topScore > 0.9f && topAnomaly != null -> {
                val pctStr = if (topAnomaly.deviationPercent.isFinite()) {
                    " (${String.format(Locale.US, "%.1f", topAnomaly.deviationPercent)}%)"
                } else {
                    " (Δ=${String.format(Locale.US, "%.3f", topAnomaly.deviation)})"
                }
                "High-Deviation Exploratory Signal: ${topAnomaly.observedValue}$pctStr"
            }
            domains.isEmpty() -> "No Observations Loaded"
            else -> "Cross-Domain Exploratory Pattern: ${domains.joinToString(" + ")}"
        }
    }

    // SYN-181: Removed circular +0.3 bonus for hypothesis title containing "unclassified"
    private fun calculateNovelty(observations: List<Observation>, anomalies: List<Anomaly>): Float {
        val anomalySignal = if (anomalies.isNotEmpty()) anomalies.maxOf { normalizeScore(it.anomalyScore) } else 0f
        val uniqueSources = observations.map { it.sourceId }.distinct().size
        val sourceBreadth = (uniqueSources / 15f).coerceIn(0f, 0.3f)
        return ((anomalySignal * 0.7f) + sourceBreadth).coerceIn(0f, 1f)
    }

    private fun calculateCrossDomainBreadth(observations: List<Observation>): Float {
        val domains = observations.map { it.observationType }.distinct().size
        val sources = observations.map { it.sourceId }.distinct().size
        return ((domains / 6f) * 0.6f + (sources / 15f) * 0.4f).coerceIn(0f, 1f)
    }

    // SYN-182: Unit-normalized relative uncertainty instead of averaging raw heterogeneous units
    private fun calculateDataQuality(observations: List<Observation>): Float {
        if (observations.isEmpty()) return 0f
        val relPrecisionScores = observations.map { obs ->
            if (!obs.uncertaintyKnown || !obs.uncertainty.isFinite() || obs.uncertainty <= 0f || !obs.measurement.value.isFinite() || obs.measurement.value == 0.0) {
                0f // Unknown uncertainty penalized explicitly rather than treated as zero error
            } else {
                val denom = abs(obs.measurement.value)
                val relUnc = (obs.uncertainty.toDouble() / denom).coerceIn(0.0, 1.0)
                (1.0 - relUnc).toFloat()
            }
        }
        val avgPrecision = relPrecisionScores.average().toFloat()
        val hasLocation = observations.count { it.location != null }.toFloat() / observations.size
        val hasRawData = observations.count { it.rawData.isNotBlank() }.toFloat() / observations.size
        return (avgPrecision * 0.4f + hasLocation * 0.3f + hasRawData * 0.3f).coerceIn(0f, 1f)
    }

    private fun calculateAnomalyImpact(anomalies: List<Anomaly>): Float {
        if (anomalies.isEmpty()) return 0f
        val maxScore = anomalies.maxOf { normalizeScore(it.anomalyScore) }
        val avgScore = anomalies.map { normalizeScore(it.anomalyScore) }.average().toFloat()
        val criticalCount = anomalies.count { it.severity == AnomalySeverity.CRITICAL }
        return ((maxScore * 0.5f) + (avgScore * 0.3f) + (criticalCount / 5f).coerceIn(0f, 0.2f)).coerceIn(0f, 1f)
    }

    private fun calculateCorrelationImpact(correlations: List<Correlation>): Float {
        if (correlations.isEmpty()) return 0f
        val maxStrength = correlations.map { it.strength }.filter { it.isFinite() && it in 0f..1f }.maxOrNull() ?: 0f
        val causalCount = correlations.count { it.correlationType == CorrelationType.CAUSAL && it.causalityEstablished }
        val crossDomainCount = correlations.count { it.domains.distinct().size > 1 }
        return ((maxStrength * 0.5f) + (causalCount / 3f).coerceIn(0f, 0.25f) + (crossDomainCount / 5f).coerceIn(0f, 0.25f)).coerceIn(0f, 1f)
    }

    // SYN-183: Reproducibility requires public source, raw payload provenance, event timestamps, and coordinates
    private fun calculateReproducibility(observations: List<Observation>): Float {
        if (observations.isEmpty()) return 0f
        val publicSources = observations.count {
            it.sourceId in setOf("nasa", "usgs", "open_meteo", "pubmed", "arxiv", "gaia", "gbif", "worldbank", "jpl", "tess", "mast")
        }.toFloat() / observations.size
        val hasRawProvenance = observations.count { it.rawData.isNotBlank() }.toFloat() / observations.size
        val hasEventTimestamps = observations.count { it.timestampIsEventTime && it.timestamp > 0L }.toFloat() / observations.size
        val hasKnownUnc = observations.count { it.uncertaintyKnown && it.uncertainty.isFinite() && it.uncertainty > 0f }.toFloat() / observations.size
        return (publicSources * 0.30f + hasRawProvenance * 0.30f + hasEventTimestamps * 0.25f + hasKnownUnc * 0.15f).coerceIn(0f, 1f)
    }

    // SYN-184: Natural scientific observations are NOT patentable inventions; never equate 3 data sources with patentable method innovation.
    private fun assessPatentPotential(
        observations: List<Observation>,
        anomalies: List<Anomaly>,
        correlations: List<Correlation>,
        noveltyScore: Float
    ): PatentPotential {
        val hasEstablishedUtility = correlations.any { it.strength > 0.6f && it.causalityEstablished }
        val technicalSignal = if (anomalies.any { normalizeScore(it.anomalyScore) > 0.7f }) 0.15f else 0f
        val novelty = (noveltyScore * 0.4f + technicalSignal).coerceIn(0f, 0.5f)
        val utility = if (hasEstablishedUtility) 0.5f else 0.0f
        val nonObviousness = 0.0f // Cannot be determined without legal prior-art search & inventive-step review

        val patentClass = when {
            observations.any { it.observationType == ObservationType.BIOLOGICAL } -> "C12N (Reference domain only — natural phenomena are non-patentable)"
            observations.any { it.observationType == ObservationType.ASTRONOMICAL } -> "G01V (Reference domain only — observational data are non-patentable)"
            observations.any { it.observationType == ObservationType.GEOLOGICAL } -> "G01V (Reference domain only)"
            observations.any { it.observationType == ObservationType.ATMOSPHERIC } -> "G01W (Reference domain only)"
            else -> null
        }

        return PatentPotential(
            score = 0f, // not assessed
            noveltyScore = 0f, // prior art not assessed
            utilityScore = 0f, // utility not independently assessed
            nonObviousnessScore = nonObviousness,
            priorArtDensity = 0f, // legacy placeholder; prior art not assessed
            recommendedPatentClass = patentClass
        )
    }

    // SYN-186: Explicitly label publication/citation metrics as internal heuristic triage indicators
    private fun assessPublicationPotential(
        observations: List<Observation>,
        correlations: List<Correlation>,
        overallScore: Float
    ): PublicationPotential {
        val domains = observations.map { it.observationType.name }.distinct().size
        val journalTier = when {
            overallScore > 0.85f && domains >= 4 -> "Internal triage: high multi-domain convergence — requires independent replication & peer review"
            overallScore > 0.70f && domains >= 3 -> "Internal triage: multi-domain signal — candidate for structured replication study"
            overallScore > 0.55f -> "Internal triage: exploratory note — verify against calibration baselines"
            else -> "Internal triage: preliminary exploratory pattern — insufficient for publication"
        }
        val heuristicPriorityIndex = (overallScore * 0.6f + (domains / 6f) * 0.2f + (correlations.size / 10f).coerceAtMost(1f) * 0.2f).coerceIn(0f, 1f)
        val interdisciplinary = (domains / 6f).coerceIn(0f, 1f)
        val reproducibility = calculateReproducibility(observations)

        return PublicationPotential(
            score = overallScore,
            journalImpactEstimate = journalTier,
            citationPotential = 0f, // no citation forecast
            interdisciplinaryAppeal = interdisciplinary,
            reproducibilityScore = reproducibility
        )
    }

    // SYN-185: Do NOT equate hypothesis contradictionCount > 0 or generic "unclassified" titles with paradigm-shift proof.
    private fun calculateParadigmShiftScore(
        observations: List<Observation>,
        anomalies: List<Anomaly>,
        overallScore: Float
    ): Float {
        val obsById = observations.associateBy { it.id }
        val multiDomainHighSigma = anomalies
            .filter { normalizeScore(it.anomalyScore) >= 0.8f }
            .mapNotNull { obsById[it.observationId]?.observationType }
            .distinct()
            .size >= 2
        val base = if (multiDomainHighSigma) overallScore * 0.4f else overallScore * 0.15f
        return base.coerceIn(0f, 0.5f)
    }

    private fun generateRecommendedActions(
        overallScore: Float,
        patentPotential: PatentPotential,
        publicationPotential: PublicationPotential,
        observations: List<Observation>
    ): List<String> {
        val actions = mutableListOf<String>()
        if (overallScore > 0.80f) {
            actions.add("Document raw data provenance, event timestamps, and processing methodology for independent replication")
            actions.add("Perform blind null-hypothesis and instrumental-artifact checks before making discovery claims")
        }
        if (patentPotential.score > 0.50f) {
            actions.add("Review existing scientific literature and prior methodology in ${patentPotential.recommendedPatentClass ?: "relevant technical domains"}")
        }
        if (publicationPotential.citationPotential > 0.75f) {
            actions.add("Triage note: ${publicationPotential.journalImpactEstimate}")
            actions.add("Validate findings with independent observational instruments before drafting a manuscript")
        }
        if (observations.size < 20) {
            actions.add("Collect additional independent observations to strengthen statistical power")
        }
        if (observations.map { it.sourceId }.distinct().size < 3) {
            actions.add("Expand to additional independent data sources for cross-validation")
        }
        actions.add("Archive raw data + reproducible processing pipeline for independent audit")
        return actions.distinct()
    }

    private fun identifyRiskFactors(observations: List<Observation>, anomalies: List<Anomaly>, hypotheses: List<Hypothesis>): List<RiskFactor> {
        val risks = mutableListOf<RiskFactor>()
        if (observations.map { it.sourceId }.distinct().size < 3) {
            risks.add(RiskFactor("Limited source diversity — may reflect single-source systematic artifact", 0.6f, true))
        }
        if (hypotheses.any { it.contradictionCount > it.evidenceCount }) {
            risks.add(RiskFactor("Contradictory evidence exceeds supporting evidence", 0.7f, true))
        }
        if (observations.count { !it.uncertaintyKnown } > observations.size * 0.5) {
            risks.add(RiskFactor("Over 50% of observations lack reported measurement uncertainties", 0.65f, true))
        }
        if (observations.count { !it.timestampIsEventTime } > 0) {
            risks.add(RiskFactor("Some observations carry fetch time rather than verified event time", 0.55f, true))
        }
        if (anomalies.any { it.possibleCauses.any { c -> c.explanation.contains("calibration", ignoreCase = true) && c.probability > 0.3f } }) {
            risks.add(RiskFactor("Potential calibration error flagged in anomalous measurements", 0.5f, true))
        }
        if (observations.count { it.location != null } < observations.size * 0.3f) {
            risks.add(RiskFactor("Most observations lack spatial coordinates — limits spatial correlation validity", 0.4f, false))
        }
        return risks
    }
}
