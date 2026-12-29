package com.synthesis.engine.discovery

import com.synthesis.domain.model.*
import com.synthesis.engine.normalizer.DataNormalizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pair fraction for two independent continuous uniforms on the same interval.
 * Two excluded corners of side span - halfWindow give 1 - (1 - w/T)^2.
 * This is a geometric reference, not a FAP for observations with fitted coverage.
 */
internal fun uniformWindowPairFraction(spanMs: Long, halfWindowMs: Long): Double {
    require(spanMs > 0L && halfWindowMs >= 0L)
    val ratio = (halfWindowMs.toDouble() / spanMs.toDouble()).coerceAtMost(1.0)
    return ratio * (2.0 - ratio)
}

@Singleton
class PatternDetector @Inject constructor(
    private val normalizer: DataNormalizer
) {

    data class DetectedPattern(
        val patternType: PatternType,
        val description: String,
        val significance: Float,
        val involvedObservations: List<String>,
        val involvedSources: List<String>,
        val domains: List<String>
    )

    fun detectHiddenPatterns(observations: List<Observation>): List<DetectedPattern> {
        val unique = observations.groupBy { it.id }.values.filter { it.distinct().size == 1 }.map { it.first() }
        if (unique.size < 6) return emptyList()
        val patterns = mutableListOf<DetectedPattern>()

        patterns.addAll(detectTemporalCoincidences(unique))
        patterns.addAll(detectSpatialClusters(unique))
        patterns.addAll(detectCrossDomainCorrelations(unique))
        patterns.addAll(detectThresholdViolations(unique))
        patterns.addAll(detectPredictiveSignals(unique))
        patterns.addAll(detectEmergentProperties(unique))

        return patterns.sortedByDescending { it.significance }
    }

    // 1. SYN-213: Temporal coincidences strictly on verified event timestamps with uniform-span null model.
    private fun detectTemporalCoincidences(observations: List<Observation>): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()
        val window = 604800000L // ±7 days in ms
        val timed = observations.filter { it.timestampIsEventTime && it.timestamp > 0L }
        val byType = timed.groupBy { it.observationType }
        val types = byType.keys.toList()

        for (i in types.indices) {
            for (j in i + 1 until types.size) {
                val typeA = types[i]
                val typeB = types[j]
                val obsA = byType[typeA] ?: continue
                val obsB = byType[typeB] ?: continue
                val totalPairs = obsA.size.toLong() * obsB.size.toLong()
                if (totalPairs <= 0) continue

                var matchedPairs = 0L
                val involved = mutableListOf<String>()
                val sources = mutableSetOf<String>()

                obsA.forEach { a ->
                    obsB.forEach { b ->
                        if (abs(a.timestamp - b.timestamp) < window) {
                            matchedPairs++
                            involved.add(a.id)
                            involved.add(b.id)
                            sources.add(a.sourceName)
                            sources.add(b.sourceName)
                        }
                    }
                }

                if (matchedPairs >= 2) {
                    val allTimes = obsA.map { it.timestamp } + obsB.map { it.timestamp }
                    val spanMs = (allTimes.maxOrNull() ?: 0L) - (allTimes.minOrNull() ?: 0L)
                    if (spanMs <= 0L) continue
                    val bgFraction = uniformWindowPairFraction(spanMs, window)
                    val pairFraction = matchedPairs.toDouble() / totalPairs.toDouble()
                    val excess = if (bgFraction >= 0.999) 0.0 else ((pairFraction - bgFraction) / (1.0 - bgFraction)).coerceIn(0.0, 1.0)
                    if (excess > 0.3) {
                        patterns.add(
                            DetectedPattern(
                                patternType = PatternType.TEMPORAL_COINCIDENCE,
                                description = "$matchedPairs/$totalPairs coincident observation pairs (${String.format(Locale.US, "%.1f", pairFraction * 100)}% vs ${String.format(Locale.US, "%.1f", bgFraction * 100)}% idealized uniform-span reference) between ${typeA.name} and ${typeB.name} within ±7 days. " +
                                    "Sources: ${sources.joinToString()}. Exploratory co-occurrence only. Observing windows are not modeled; not a p-value or evidence of causality.",
                                significance = excess.toFloat(),
                                involvedObservations = involved.distinct(),
                                involvedSources = sources.toList(),
                                domains = listOf(typeA.name, typeB.name)
                            )
                        )
                    }
                }
            }
        }
        return patterns
    }

    // 2. SYN-214, SYN-215: Permutation-invariant single-linkage connected-component clustering (WGS84 only),
    // reporting actual cluster diameter and normalized density ratio instead of size/10 heuristic.
    private fun detectSpatialClusters(observations: List<Observation>): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()
        val withLoc = observations.filter { it.location != null && it.location.coordinateFrame.equals("WGS84", ignoreCase = true) }
        if (withLoc.size < 4) return patterns

        val linkThresholdKm = 100.0
        val n = withLoc.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[ra] = rb
        }

        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val d = normalizer.calculateDistance(withLoc[i].location!!, withLoc[j].location!!)
                if (d.isFinite() && d < linkThresholdKm) {
                    union(i, j)
                }
            }
        }

        val components = (0 until n).groupBy { find(it) }.values.map { idxs -> idxs.map { withLoc[it] } }
        components.filter { it.size >= 3 }.forEach { cluster ->
            var maxDiameterKm = 0.0
            for (i in cluster.indices) {
                for (j in i + 1 until cluster.size) {
                    val d = normalizer.calculateDistance(cluster[i].location!!, cluster[j].location!!)
                    if (d.isFinite() && d > maxDiameterKm) maxDiameterKm = d
                }
            }
            val types = cluster.map { it.observationType.name }.distinct()
            val sources = cluster.map { it.sourceName }.distinct()
            // Fraction of total geolocated points concentrated in this component (never arbitrary size/10)
            val concentrationRatio = (cluster.size.toFloat() / withLoc.size.toFloat()).coerceIn(0f, 1f)
            patterns.add(
                DetectedPattern(
                    patternType = PatternType.SPATIAL_CLUSTER,
                    description = "Single-linkage spatial component (link threshold ${linkThresholdKm.toInt()} km, actual diameter ${String.format(Locale.US, "%.1f", maxDiameterKm)} km): ${cluster.size}/${withLoc.size} WGS84 observations. " +
                        "Domains: ${types.joinToString()}. Sources: ${sources.joinToString()}. Exploratory spatial grouping; formal spatial null-model test required.",
                    significance = concentrationRatio,
                    involvedObservations = cluster.map { it.id },
                    involvedSources = sources,
                    domains = types
                )
            )
        }
        return patterns
    }

    // 3. SYN-216, SYN-217: Homogeneous grouping by (observationType, unit), preserving valid 0.0 values
    // and excluding records without event timestamps.
    private fun detectCrossDomainCorrelations(observations: List<Observation>): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()
        val valid = observations.filter { it.timestampIsEventTime && it.timestamp > 0L && it.measurement.value.isFinite() }
        val bySeries = valid.filter { it.entity.isNotBlank() && it.measurement.unit.isNotBlank() }.groupBy { Triple(it.observationType, it.measurement.unit.trim(), it.entity.trim() to it.sourceId) }
        val seriesKeys = bySeries.keys.toList()
        val comparisons = (seriesKeys.size.toLong() * (seriesKeys.size - 1) / 2).coerceAtLeast(1L)

        for (i in seriesKeys.indices) {
            for (j in i + 1 until seriesKeys.size) {
                val (typeA, unitA) = seriesKeys[i]
                val (typeB, unitB) = seriesKeys[j]
                if (typeA == typeB) continue
                val obsA = bySeries[seriesKeys[i]] ?: continue
                val obsB = bySeries[seriesKeys[j]] ?: continue
                if (obsA.size < 3 || obsB.size < 3) continue

                val binSizeMs = 86400000L
                val binsA = obsA.groupBy { it.timestamp / binSizeMs }
                val binsB = obsB.groupBy { it.timestamp / binSizeMs }
                val commonBins = binsA.keys.intersect(binsB.keys).sorted()

                if (commonBins.size < 3) continue

                val pairedValuesA = commonBins.map { bin -> binsA[bin]!!.map { it.measurement.value }.average() }
                val pairedValuesB = commonBins.map { bin -> binsB[bin]!!.map { it.measurement.value }.average() }

                val corr = pearsonCorrelation(pairedValuesA, pairedValuesB)
                val df = (commonBins.size - 2).coerceAtLeast(1)
                val rClamped = corr.toDouble().coerceIn(-0.999999, 0.999999)
                val tStat = abs(rClamped) * sqrt(df.toDouble() / (1.0 - rClamped * rClamped))
                val pVal = com.synthesis.engine.physics.AstrophysicsConstants.studentTTwoTailedPValue(tStat, df)

                if (abs(corr) > 0.6f && pVal.isFinite() && pVal >= 0.0 && pVal < 0.05 / comparisons) {
                    val direction = if (corr > 0) "positive co-variation" else "inverse relationship (anti-correlation)"
                    val pText = if (pVal < 0.0001) "p < 0.0001" else String.format(Locale.US, "p = %.4f", pVal)
                    patterns.add(
                        DetectedPattern(
                            patternType = PatternType.STATISTICAL_OUTLIER,
                            description = "Time-aligned co-variation ($direction, Pearson r=${String.format(Locale.US, "%.3f", corr)}, $pText, N=${commonBins.size} synchronous 24h bins) between ${typeA.name} [$unitA] and ${typeB.name} [$unitB]. " +
                                "Nominal p-value assumes independent non-autocorrelated bins; screening threshold 0.05/$comparisons (Bonferroni upper bound); exploratory only.",
                            significance = abs(corr),
                            involvedObservations = (obsA.filter { it.timestamp / binSizeMs in commonBins } +
                                obsB.filter { it.timestamp / binSizeMs in commonBins }).map { it.id },
                            involvedSources = (obsA + obsB).map { it.sourceName }.distinct(),
                            domains = listOf(typeA.name, typeB.name)
                        )
                    )
                }
            }
        }
        return patterns
    }

    // 4. SYN-218, SYN-222: Require >= 2 distinct independent sources on the same day before claiming multi-source threshold violation.
    private fun detectThresholdViolations(observations: List<Observation>): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()
        val anomalous = observations.filter { it.timestampIsEventTime && it.timestamp > 0L && isSignificantDeviation(it, 0.15) }
        if (anomalous.size < 3) return patterns

        val byTimeWindow = anomalous.groupBy { it.timestamp / 86400000L }
        byTimeWindow.forEach { (day, obs) ->
            val sources = obs.map { it.sourceName }.distinct()
            if (obs.size >= 3 && sources.size >= 2) {
                val types = obs.map { it.observationType.name }.distinct()
                patterns.add(
                    DetectedPattern(
                        patternType = PatternType.THRESHOLD_VIOLATION,
                        description = "Synchronized threshold violation: ${obs.size} anomalous measurements from ${sources.size} distinct sources on UTC day $day. " +
                            "Domains: ${types.joinToString()}. Requires independent verification to distinguish physical event from shared systematic offset.",
                        significance = (sources.size.toFloat() / 4f).coerceIn(0.3f, 1f),
                        involvedObservations = obs.map { it.id },
                        involvedSources = sources,
                        domains = types
                    )
                )
            }
        }
        return patterns
    }

    // 5. SYN-219, SYN-220, SYN-221: Homogeneous series by (sourceId, unit), strictly reject zero time span
    // (never fabricate artificial 1-day spacing from identical timestamps), and handle zero baseline safely.
    private fun detectPredictiveSignals(observations: List<Observation>): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()
        val valid = observations.filter { it.timestampIsEventTime && it.timestamp > 0L && it.measurement.value.isFinite() }
        val bySeries = valid.filter { it.entity.isNotBlank() }.groupBy { Triple(it.sourceId, it.observationType, it.measurement.unit.trim()) to it.entity.trim() }

        bySeries.forEach { (key, obs) ->
            if (obs.size < 5) return@forEach
            val sorted = obs.groupBy { it.timestamp }.values.filter { group -> group.map { it.measurement.value }.distinct().size == 1 }.map { it.first() }.sortedBy { it.timestamp }
            if (sorted.size < 5) return@forEach
            val t0 = sorted.first().timestamp
            val timesDays = sorted.map { (it.timestamp - t0) / 86400000.0 }
            val values = sorted.map { it.measurement.value }
            val regression = computeLinearTrend(timesDays, values)
            if (regression.insufficientTimeSpan) return@forEach

            if (abs(regression.pearsonR) > 0.7 && regression.pValue.isFinite() && regression.pValue >= 0.0 && regression.pValue < 0.05 / bySeries.size) {
                val direction = if (regression.slopePerDay > 0) "increasing" else "decreasing"
                val lastValue = values.last()
                val firstValue = values.first()
                val deltaAbs = lastValue - firstValue
                val unit = sorted.firstOrNull()?.measurement?.unit?.ifBlank { "units" } ?: "units"
                val changeText = if (abs(firstValue) > 1e-6) {
                    val pct = (deltaAbs / abs(firstValue)) * 100.0
                    "${String.format(Locale.US, "%+.4f", deltaAbs)} $unit (${String.format(Locale.US, "%+.1f", pct)}%)"
                } else {
                    "${String.format(Locale.US, "%+.4f", deltaAbs)} $unit (relative % undefined for zero baseline)"
                }
                val pText = if (regression.pValue < 0.0001) "p < 0.0001" else String.format(Locale.US, "p = %.4f", regression.pValue)

                patterns.add(
                    DetectedPattern(
                        patternType = PatternType.PREDICTIVE_SIGNAL,
                        description = "Exploratory $direction OLS trend in ${sorted.firstOrNull()?.sourceName} [$unit] " +
                            "(slope=${String.format(Locale.US, "%.4f", regression.slopePerDay)} $unit/day, " +
                            "Pearson r=${String.format(Locale.US, "%.3f", regression.pearsonR)}, $pText; assumes independent errors; screening threshold 0.05/${bySeries.size}). " +
                            "Net change: $changeText over ${sorted.size} distinct timestamps.",
                        significance = abs(regression.pearsonR).toFloat().coerceIn(0.3f, 1f),
                        involvedObservations = sorted.map { it.id },
                        involvedSources = listOf(sorted.firstOrNull()?.sourceName ?: key.first.first),
                        domains = listOf(key.first.second.name)
                    )
                )
            }
        }
        return patterns
    }

    // 6. SYN-223: Emit PatternType.TEMPORAL_SEQUENCE (never CAUSAL_CHAIN) with explicit non-causality warning.
    private fun detectEmergentProperties(observations: List<Observation>): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()
        val valid = observations.filter { it.timestampIsEventTime && it.timestamp > 0L }
        val domains = valid.map { it.observationType.name }.distinct()
        if (domains.size < 3) return patterns

        val sorted = valid.sortedBy { it.timestamp }
        val chainLength = 3
        val window = 864000000L // 10 days

        for (i in 0..(sorted.size - chainLength)) {
            val a = sorted[i]
            val b = sorted[i + 1]
            val c = sorted[i + 2]
            if (a.observationType != b.observationType && b.observationType != c.observationType && a.observationType != c.observationType &&
                c.timestamp > a.timestamp &&
                c.timestamp - a.timestamp < window &&
                listOf(a, b, c).all { isSignificantDeviation(it, 0.10) }
            ) {
                val spanDays = ((c.timestamp - a.timestamp) / 86400000.0).coerceAtLeast(0.01)
                val temporalCompactness = (1.0 - (spanDays / 10.0)).toFloat().coerceIn(0.35f, 0.90f)
                patterns.add(
                    DetectedPattern(
                        patternType = PatternType.TEMPORAL_SEQUENCE,
                        description = "Sequential multi-domain anomaly ordering across 3 domains: ${a.observationType.name} -> ${b.observationType.name} -> ${c.observationType.name} " +
                            "within ${String.format(Locale.US, "%.1f", spanDays)} days (temporal sequence only; causality NOT established).",
                        significance = temporalCompactness,
                        involvedObservations = listOf(a.id, b.id, c.id),
                        involvedSources = listOf(a.sourceName, b.sourceName, c.sourceName),
                        domains = listOf(a.observationType.name, b.observationType.name, c.observationType.name)
                    )
                )
            }
        }
        return patterns
    }

    private fun isSignificantDeviation(obs: Observation, thresholdPct: Double): Boolean {
        val dev = obs.measurement.deviation ?: return false
        if (!dev.isFinite()) return false
        val expected = obs.measurement.expectedValue
        val unit = obs.measurement.unit.trim()

        if (obs.observationType == ObservationType.GEOLOGICAL && unit in setOf("Mw", "ML", "Ms", "mb", "magnitude")) return abs(dev) >= 0.8
        if (unit == "kPa") return abs(dev) >= 1.5
        if (unit == "hPa") return abs(dev) >= 15.0
        if (unit == "°C") return abs(dev) >= 3.0
        if (expected != null && expected.isFinite() && expected != 0.0) return (abs(dev) / abs(expected)) >= thresholdPct
        // SYN-222: Do not invent an arbitrary unitless threshold (thresholdPct * 100) when expected value is missing
        return false
    }

    private fun pearsonCorrelation(x: List<Double>, y: List<Double>): Float {
        val n = x.size
        if (n < 3 || n != y.size || x.any { !it.isFinite() } || y.any { !it.isFinite() }) return Float.NaN
        val sx = x.maxOf { abs(it) }
        val sy = y.maxOf { abs(it) }
        if (sx == 0.0 || sy == 0.0) return Float.NaN
        val meanX = x.map { it / sx }.average()
        val meanY = y.map { it / sy }.average()
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for (i in 0 until n) {
            val dx = x[i] / sx - meanX
            val dy = y[i] / sy - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        return if (denX > 0 && denY > 0) (num / sqrt(denX * denY)).toFloat().coerceIn(-1f, 1f) else Float.NaN
    }

    private data class LinearTrendResult(
        val slopePerDay: Double,
        val pearsonR: Double,
        val pValue: Double,
        val insufficientTimeSpan: Boolean = false
    )

    private fun computeLinearTrend(timesDays: List<Double>, values: List<Double>): LinearTrendResult {
        val n = minOf(timesDays.size, values.size)
        if (n < 3) return LinearTrendResult(0.0, 0.0, 1.0, insufficientTimeSpan = true)

        // SYN-219: Reject identical timestamps instead of fabricating unit-day index spacing
        val span = (timesDays.take(n).maxOrNull() ?: 0.0) - (timesDays.take(n).minOrNull() ?: 0.0)
        if (span <= 1e-6) {
            return LinearTrendResult(0.0, 0.0, 1.0, insufficientTimeSpan = true)
        }
        val x = timesDays.take(n)
        val y = values.take(n)

        val meanX = x.average()
        val meanY = y.average()
        var sumXY = 0.0
        var sumXX = 0.0
        var sumYY = 0.0
        for (i in 0 until n) {
            val dx = x[i] - meanX
            val dy = y[i] - meanY
            sumXY += dx * dy
            sumXX += dx * dx
            sumYY += dy * dy
        }
        if (sumXX <= 1e-12 || sumYY <= 1e-12) return LinearTrendResult(0.0, 0.0, 1.0, insufficientTimeSpan = false)

        val slope = sumXY / sumXX
        val r = (sumXY / sqrt(sumXX * sumYY)).coerceIn(-0.999999, 0.999999)
        val df = (n - 2).coerceAtLeast(1)
        val tStat = abs(r) * sqrt(df.toDouble() / (1.0 - r * r))
        val pVal = com.synthesis.engine.physics.AstrophysicsConstants.studentTTwoTailedPValue(tStat, df)
        return LinearTrendResult(slopePerDay = slope, pearsonR = r, pValue = pVal, insufficientTimeSpan = false)
    }
}
