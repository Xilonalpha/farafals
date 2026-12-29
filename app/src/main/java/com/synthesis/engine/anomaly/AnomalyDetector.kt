package com.synthesis.engine.anomaly

import com.synthesis.data.local.entity.ObservationEntity
import com.synthesis.domain.model.Anomaly
import com.synthesis.domain.model.AnomalySeverity
import com.synthesis.domain.model.Observation
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Statistical Z-Score & Robust MAD Anomaly Detector (SYN-065, SYN-066).
 * - Groups observations strictly into homogeneous (sourceId, observationType, entity-class, unit) series.
 * - Uses robust Modified Z-Score (0.6745 * |x - median| / MAD) when MAD > 0, falling back to
 *   sample standard deviation Z-score when MAD is zero (e.g., tied baselines with an isolated outlier).
 * - Leaves relative deviationPercent as Double.NaN (deviationPercentDefined = false) whenever
 *   expectedValue == 0, preventing fabricated 100x scaling of absolute deviations.
 */
@Singleton
class AnomalyDetector @Inject constructor() {

    companion object {
        const val DEFAULT_Z_THRESHOLD = 2.0

        private fun stableMeanStd(values: List<Double>): Pair<Double, Double> {
            val scale = values.maxOf { abs(it) }
            if (scale == 0.0) return 0.0 to 0.0
            val normalized = values.map { it / scale }
            val mean = normalized.average()
            val variance = normalized.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
            return (mean * scale) to (sqrt(variance) * scale)
        }
    }

    private fun medianOf(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) sorted[mid - 1] / 2.0 + sorted[mid] / 2.0 else sorted[mid]
    }

    private fun scaleInvariantEps(values: List<Double>): Double {
        val maxAbs = values.maxOfOrNull { abs(it) } ?: 0.0
        return if (maxAbs > 0.0) Math.ulp(maxAbs) else 0.0
    }

    private fun computeRobustAndSampleStats(values: List<Double>): StatsSummary? {
        if (values.size < 3 || values.any { !it.isFinite() }) return null
        val (mean, std) = stableMeanStd(values)
        val median = medianOf(values)
        val mad = medianOf(values.map { abs(it - median) })
        val robustSigma = mad / 0.67448975
        val eps = scaleInvariantEps(values)
        if (!mean.isFinite() || !std.isFinite() || !robustSigma.isFinite()) return null
        if (robustSigma <= eps && std <= eps) return null
        return StatsSummary(
            values = values,
            mean = mean,
            std = std,
            median = median,
            robustSigma = robustSigma,
            eps = eps
        )
    }

    private data class StatsSummary(
        val values: List<Double>,
        val mean: Double,
        val std: Double,
        val median: Double,
        val robustSigma: Double,
        val eps: Double
    ) {
        /**
         * SYN-401 & SYN-404: Scale-invariant outlier score that avoids the (n-1)/sqrt(n) small-n ceiling
         * by using Leave-One-Out (Jackknife) baseline dispersion whenever MAD == 0 or n <= 10.
         */
        fun groupBaselineAndSigmaExcluding(indexToExclude: Int): Pair<Double, Double> {
            val others = values.filterIndexed { idx, _ -> idx != indexToExclude }
            if (others.size < 2) {
                val base = if (robustSigma > eps) median else mean
                val sig = if (robustSigma > eps) robustSigma else std
                return base to sig
            }
            val (looMean, looStd) = stableMeanStd(others)
            return if (robustSigma > eps && values.size > 10) {
                median to robustSigma
            } else {
                looMean to looStd
            }
        }

        fun effectiveZAt(index: Int, value: Double, explicitExpected: Double? = null): Triple<Double, Double, Double> {
            val (looBase, looSigma) = groupBaselineAndSigmaExcluding(index)
            val reference = explicitExpected?.takeIf { it.isFinite() } ?: looBase
            val diff = value - reference
            if (!diff.isFinite()) return Triple(reference, diff, Double.NaN)
            if (abs(diff) <= eps) return Triple(reference, 0.0, 0.0)
            val z = when {
                looSigma > eps -> abs(diff) / looSigma
                robustSigma > eps -> abs(diff) / robustSigma
                // All other (n-1) values are identical within scale-invariant eps, while this value differs
                abs(diff) > eps -> Double.NaN
                else -> 0.0
            }
            return Triple(reference, diff, z)
        }
    }

    private fun homogeneousGroupKey(obs: Observation): List<String> {
        val unitKey = obs.measurement.unit.trim()
        val typeKey = obs.observationType.name
        return listOf(obs.investigationId, obs.sourceId, obs.entity, typeKey, unitKey)
    }

    fun detectAnomalies(
        observations: List<Observation>,
        zThreshold: Double = DEFAULT_Z_THRESHOLD
    ): List<Anomaly> {
        if (observations.isEmpty() || !zThreshold.isFinite() || zThreshold <= 0.0) return emptyList()

        val anomalies = mutableListOf<Anomaly>()
        val grouped = observations.groupBy { it.id }.values.mapNotNull { copies -> copies.distinct().singleOrNull() }.groupBy { homogeneousGroupKey(it) }

        for ((_, group) in grouped) {
            val finiteIndexed = group.mapIndexedNotNull { idx, obs ->
                if (obs.measurement.value.isFinite()) idx to obs else null
            }
            val finiteValues = finiteIndexed.map { it.second.measurement.value }
            val stats = computeRobustAndSampleStats(finiteValues) ?: continue

            finiteIndexed.forEachIndexed { localIdx, (_, obs) ->
                // SYN-403: Evaluate Z-score and deviation against the SAME reference
                val (reference, consistentDeviation, zScore) = stats.effectiveZAt(
                    index = localIdx,
                    value = obs.measurement.value,
                    explicitExpected = obs.measurement.expectedValue
                )

                if (!zScore.isFinite() || zScore < zThreshold) return@forEachIndexed

                // SYN-065: Relative percentage is mathematically undefined when reference == 0.
                val deviationPct = if (reference.isFinite() && reference != 0.0) {
                    (abs(consistentDeviation) / abs(reference)) * 100.0
                } else {
                    Double.NaN
                }

                val hasDefinedRelativePct = deviationPct.isFinite()
                val score = ((zScore / 6.0) * 100.0).coerceIn(10.0, 100.0)
                val severity = when {
                    zScore >= 5.0 -> AnomalySeverity.CRITICAL
                    zScore >= 3.5 -> AnomalySeverity.HIGH
                    zScore >= 2.5 -> AnomalySeverity.MEDIUM
                    else -> AnomalySeverity.LOW
                }

                anomalies.add(
                    Anomaly(
                        investigationId = obs.investigationId,
                        observationId = obs.id,
                        expectedValue = reference,
                        observedValue = obs.measurement.value,
                        deviation = consistentDeviation,
                        deviationPercent = if (hasDefinedRelativePct) deviationPct else Double.NaN,
                        anomalyScore = score,
                        severity = severity,
                        deviationPercentDefined = hasDefinedRelativePct
                    )
                )
            }
        }

        return anomalies.sortedByDescending { it.anomalyScore }
    }

    /**
     * SYN-402: Unified threshold (default 2.0, identical to [detectAnomalies]) and LOO small-n support.
     */
    fun detectAnomaliesEntities(
        observations: List<ObservationEntity>,
        zThreshold: Double = DEFAULT_Z_THRESHOLD
    ): List<String> {
        if (observations.isEmpty() || !zThreshold.isFinite() || zThreshold <= 0.0) return emptyList()
        val result = mutableListOf<String>()
        for ((_, group) in observations.groupBy { it.id }.values.mapNotNull { copies -> copies.distinct().singleOrNull() }.groupBy { listOf(it.investigationId, it.sourceId, it.entity, it.observationType.toString(), it.unit.trim()) }) {
            val finiteEntities = group.filter { it.value.isFinite() }
            val values = finiteEntities.map { it.value }
            val stats = computeRobustAndSampleStats(values) ?: continue
            finiteEntities.forEachIndexed { localIdx, entity ->
                val (_, _, z) = stats.effectiveZAt(
                    index = localIdx,
                    value = entity.value,
                    explicitExpected = entity.expectedValue
                )
                if (z.isFinite() && z >= zThreshold) result.add(entity.id)
            }
        }
        return result
    }
}
