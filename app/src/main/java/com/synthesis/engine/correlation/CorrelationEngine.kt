package com.synthesis.engine.correlation

import com.synthesis.domain.model.*
import com.synthesis.engine.normalizer.DataNormalizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

@Singleton
class CorrelationEngine @Inject constructor(
    private val normalizer: DataNormalizer
) {

    fun findCorrelations(observations: List<Observation>): List<Correlation> {
        return observations.groupBy { it.investigationId }
            .flatMap { (id, scoped) -> correlate(scoped, id) }
            .sortedByDescending { it.strength }
    }

    fun correlate(observations: List<Observation>, investigationId: String): List<Correlation> {
        val correlations = mutableListOf<Correlation>()
        val groupedBySource = observations.groupBy { it.sourceId }
        val sources = groupedBySource.keys.toList()
        val totalPairsTested = (sources.size.toLong() * (sources.size - 1)) / 2

        for (i in sources.indices) {
            for (j in i + 1 until sources.size) {
                val sourceA = sources[i]
                val sourceB = sources[j]
                val obsA = groupedBySource[sourceA] ?: emptyList()
                val obsB = groupedBySource[sourceB] ?: emptyList()

                val nameA = obsA.firstOrNull()?.sourceName ?: sourceA
                val nameB = obsB.firstOrNull()?.sourceName ?: sourceB
                val domainA = obsA.firstOrNull()?.observationType?.name ?: ""
                val domainB = obsB.firstOrNull()?.observationType?.name ?: ""

                // SYN-039, SYN-054: Temporal coincidence strictly on records with verified event timestamps
                // and background-adjusted excess over uniform span overlap.
                val temporalResult = calculateTemporalCorrelation(obsA, obsB)
                if (temporalResult.excessCoincidence > 0.2f && temporalResult.matchedPairs >= 2) {
                    correlations.add(
                        Correlation(
                            id = "${investigationId}_corr_temp_${sourceA}_${sourceB}",
                            investigationId = investigationId,
                            sourceA = nameA,
                            sourceB = nameB,
                            correlationType = CorrelationType.TEMPORAL,
                            strength = temporalResult.excessCoincidence,
                            description = buildTemporalDescription(nameA, nameB, temporalResult),
                            causalityEstablished = false,
                            domains = listOf(domainA, domainB).filter { it.isNotBlank() }
                        )
                    )
                }

                // Spatial correlation (WGS84 terrestrial coordinates only; excludes ICRS celestial frames)
                val spatialResult = calculateSpatialCorrelation(obsA, obsB)
                if (spatialResult.pairFraction > 0.2f && spatialResult.matchedPairs >= 1) {
                    correlations.add(
                        Correlation(
                            id = "${investigationId}_corr_spatial_${sourceA}_${sourceB}",
                            investigationId = investigationId,
                            sourceA = nameA,
                            sourceB = nameB,
                            correlationType = CorrelationType.SPATIAL,
                            strength = spatialResult.pairFraction,
                            description = buildSpatialDescription(nameA, nameB, spatialResult),
                            causalityEstablished = false,
                            domains = listOf(domainA, domainB).filter { it.isNotBlank() }
                        )
                    )
                }

                // SYN-040, SYN-041: Statistical correlation keeping valid 0.0 measurements,
                // excluding non-event timestamps, reporting "pairs" (not observations), and stating
                // independence / autocorrelation / multiple-testing caveats.
                val stat = calculateStatisticalCorrelation(obsA, obsB)
                if (abs(stat.r) > 0.3f && stat.n >= 3) {
                    val relationType = if (stat.r > 0) "Direct co-variation" else "Inverse relationship (anti-correlation)"
                    val bonferroniAlpha = 0.05 / totalPairsTested.coerceAtLeast(1L)
                    val significanceNote = when {
                        stat.pValue < bonferroniAlpha ->
                            "$relationType across ${stat.n} time-aligned pairs (passes Bonferroni alpha=${String.format(Locale.US, "%.4f", bonferroniAlpha)} for $totalPairsTested source pairs; assumes independent non-autocorrelated residuals)."
                        stat.pValue < 0.05 ->
                            "$relationType across ${stat.n} time-aligned pairs (nominal p < 0.05 before multiple-testing/autocorrelation correction; exploratory only)."
                        else ->
                            "$relationType across ${stat.n} time-aligned pairs is below statistical significance (p >= 0.05); exploratory only."
                    }
                    correlations.add(
                        Correlation(
                            id = "${investigationId}_corr_stat_${sourceA}_${sourceB}",
                            investigationId = investigationId,
                            sourceA = nameA,
                            sourceB = nameB,
                            correlationType = CorrelationType.STATISTICAL,
                            strength = abs(stat.r),
                            description = "Statistical co-variation between $nameA and $nameB ($domainA vs $domainB, Pearson r=${String.format(Locale.US, "%.2f", stat.r)}, t=${String.format(Locale.US, "%.2f", stat.t)}, df=${stat.df}, ${stat.pString}). $significanceNote",
                            causalityEstablished = false,
                            domains = listOf(domainA, domainB).filter { it.isNotBlank() }
                        )
                    )
                }
            }
        }

        val anomalyObs = observations.filter { it.timestampIsEventTime && it.timestamp > 0L && isSignificantDeviation(it, 0.10) }
        if (anomalyObs.size >= 2) {
            correlations.addAll(findCrossDomainAnomalyCorrelations(anomalyObs, investigationId))
        }

        return correlations.sortedByDescending { it.strength }
    }

    private data class CoincidenceResult(
        val pairFraction: Float,
        val expectedBackgroundFraction: Float,
        val excessCoincidence: Float,
        val matchedPairs: Long,
        val totalPairs: Long
    )

    private fun calculateTemporalCorrelation(obsA: List<Observation>, obsB: List<Observation>): CoincidenceResult {
        // SYN-039, SYN-054: Strictly require real event timestamps (exclude fetch-only / unknown epochs)
        val validA = obsA.distinctBy { it.id }.filter { it.timestampIsEventTime && it.timestamp > 0L }
        val validB = obsB.distinctBy { it.id }.filter { it.timestampIsEventTime && it.timestamp > 0L }
        if (validA.isEmpty() || validB.isEmpty()) return CoincidenceResult(0f, 0f, 0f, 0, 0)

        val timeWindowMs = 86400000L * 3L // ±3 days
        var matchedPairs = 0L
        validA.forEach { a ->
            validB.forEach { b ->
                if (abs(a.timestamp - b.timestamp) < timeWindowMs) matchedPairs++
            }
        }
        val totalPairs = validA.size.toLong() * validB.size
        val rawFraction = if (totalPairs > 0) (matchedPairs.toDouble() / totalPairs).coerceIn(0.0, 1.0) else 0.0

        // Null-model background coincidence probability for uniform timestamps over the combined span:
        // P_bg ≈ min(1, 2*W / T_span) when T_span > 0; if all events share a narrower span than 2*W,
        // coincidence is trivially 100% by sampling window alone, so excess = 0.
        val allTimes = validA.map { it.timestamp } + validB.map { it.timestamp }
        val spanMs = (allTimes.maxOrNull() ?: 0L) - (allTimes.minOrNull() ?: 0L)
        val bgFraction = if (spanMs <= 2L * timeWindowMs) {
            1.0
        } else {
            ((2.0 * timeWindowMs) / spanMs.toDouble()).coerceIn(0.0, 1.0)
        }
        val excess = if (bgFraction >= 0.999) {
            0.0
        } else {
            ((rawFraction - bgFraction) / (1.0 - bgFraction)).coerceIn(0.0, 1.0)
        }
        return CoincidenceResult(
            pairFraction = rawFraction.toFloat(),
            expectedBackgroundFraction = bgFraction.toFloat(),
            excessCoincidence = excess.toFloat(),
            matchedPairs = matchedPairs,
            totalPairs = totalPairs
        )
    }

    private fun calculateSpatialCorrelation(obsA: List<Observation>, obsB: List<Observation>): CoincidenceResult {
        val distanceThreshold = 500.0 // km
        val obsAWithLoc = obsA.filter { it.location != null && it.location.coordinateFrame.equals("WGS84", ignoreCase = true) }
        val obsBWithLoc = obsB.filter { it.location != null && it.location.coordinateFrame.equals("WGS84", ignoreCase = true) }
        if (obsAWithLoc.isEmpty() || obsBWithLoc.isEmpty()) return CoincidenceResult(0f, 0f, 0f, 0, 0)

        var matches = 0L
        obsAWithLoc.forEach { a ->
            val locA = a.location ?: return@forEach
            obsBWithLoc.forEach { b ->
                val locB = b.location ?: return@forEach
                val d = normalizer.calculateDistance(locA, locB)
                if (d.isFinite() && d < distanceThreshold) matches++
            }
        }
        val totalPairs = obsAWithLoc.size.toLong() * obsBWithLoc.size
        val frac = if (totalPairs > 0) (matches.toFloat() / totalPairs.toFloat()).coerceIn(0f, 1f) else 0f
        return CoincidenceResult(frac, 0f, frac, matches, totalPairs)
    }

    data class StatisticalResult(
        val r: Float,
        val n: Int,
        val df: Int,
        val t: Double,
        val pValue: Double,
        val pString: String
    )

    private fun calculateStatisticalCorrelation(obsA: List<Observation>, obsB: List<Observation>): StatisticalResult {
        // SYN-040: Preserve physically valid 0.0 measurements (filter only non-finite & non-event timestamps).
        val validA = obsA.distinctBy { it.id }.filter { it.timestampIsEventTime && it.timestamp > 0L && it.measurement.value.isFinite() }
        val validB = obsB.distinctBy { it.id }.filter { it.timestampIsEventTime && it.timestamp > 0L && it.measurement.value.isFinite() }
        if (validA.size < 3 || validB.size < 3) return StatisticalResult(0f, 0, 0, 0.0, 1.0, "insufficient data")

        // Never average heterogeneous entities or units within one series.
        if (listOf(validA, validB).any { series -> series.map { Triple(it.entity, it.measurement.unit, it.observationType) }.distinct().size != 1 })
            return StatisticalResult(0f, 0, 0, 0.0, 1.0, "heterogeneous series")

        // Bin into 24-hour intervals to ensure true temporal synchronicity
        val binSizeMs = 86400000L
        val binsA = validA.groupBy { it.timestamp / binSizeMs }
        val binsB = validB.groupBy { it.timestamp / binSizeMs }
        val commonBins = binsA.keys.intersect(binsB.keys).sorted()

        if (commonBins.size >= 3) {
            val valuesA = commonBins.map { bin -> binsA[bin]!!.map { it.measurement.value }.average() }
            val valuesB = commonBins.map { bin -> binsB[bin]!!.map { it.measurement.value }.average() }
            return computePearsonResult(valuesA, valuesB)
        }

        // Fallback for sparse discrete events: 1-to-1 nearest neighbor matching without replacement
        val timeWindowMs = 86400000L * 3L
        val usedB = mutableSetOf<String>()
        val paired = mutableListOf<Pair<Double, Double>>()
        validA.sortedBy { it.timestamp }.forEach { a ->
            val matchB = validB
                .filter { it.id !in usedB && abs(it.timestamp - a.timestamp) <= timeWindowMs }
                .minByOrNull { abs(it.timestamp - a.timestamp) }
            if (matchB != null) {
                usedB.add(matchB.id)
                paired.add(a.measurement.value to matchB.measurement.value)
            }
        }
        if (paired.size < 3) return StatisticalResult(0f, 0, 0, 0.0, 1.0, "insufficient data")
        return computePearsonResult(paired.map { it.first }, paired.map { it.second })
    }

    private fun computePearsonResult(valuesA: List<Double>, valuesB: List<Double>): StatisticalResult {
        val n = valuesA.size
        val r = stablePearson(valuesA, valuesB)
        if (!r.isFinite()) return StatisticalResult(Float.NaN, n, n - 2, Double.NaN, Double.NaN, "undefined correlation")
        return buildStatisticalResult(r, n)
    }

    private fun stablePearson(a: List<Double>, b: List<Double>): Double {
        if (a.size != b.size || a.size < 3 || a.any { !it.isFinite() } || b.any { !it.isFinite() }) return Double.NaN
        val sa = a.maxOf { abs(it) }
        val sb = b.maxOf { abs(it) }
        if (sa == 0.0 || sb == 0.0) return Double.NaN
        val x = a.map { it / sa }
        val y = b.map { it / sb }
        val mx = x.average()
        val my = y.average()
        val dx = x.map { it - mx }
        val dy = y.map { it - my }
        val nx = sqrt(dx.sumOf { it * it })
        val ny = sqrt(dy.sumOf { it * it })
        if (nx == 0.0 || ny == 0.0) return Double.NaN
        return dx.indices.sumOf { (dx[it] / nx) * (dy[it] / ny) }.coerceIn(-1.0, 1.0)
    }

    private fun buildStatisticalResult(r: Double, n: Int): StatisticalResult {
        val df = (n - 2).coerceAtLeast(1)
        val rDouble = r.coerceIn(-1.0, 1.0)
        val t = rDouble * sqrt(df.toDouble() / (1.0 - rDouble * rDouble))
        val pVal = if (abs(rDouble) == 1.0) 0.0 else com.synthesis.engine.physics.AstrophysicsConstants.studentTTwoTailedPValue(abs(t), df)
        val pFormatted = if (pVal < 0.0001) "p < 0.0001" else String.format(Locale.US, "p = %.4f", pVal)
        val pLabel = when {
            pVal < 0.001 -> "$pFormatted (nominal; check multiple-testing & autocorrelation)"
            pVal < 0.01 -> "$pFormatted (nominal; check multiple-testing & autocorrelation)"
            pVal < 0.05 -> "$pFormatted (nominal; exploratory)"
            else -> "$pFormatted (sub-threshold / non-significant)"
        }
        return StatisticalResult(r.toFloat(), n, df, t, pVal, pLabel)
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
        return false
    }

    private fun findCrossDomainAnomalyCorrelations(
        anomalyObs: List<Observation>,
        investigationId: String
    ): List<Correlation> {
        val correlations = mutableListOf<Correlation>()
        val groupedByDomain = anomalyObs.groupBy { it.observationType }
        val domainKeys = groupedByDomain.keys.toList()

        for (i in domainKeys.indices) {
            for (j in i + 1 until domainKeys.size) {
                val domainA = domainKeys[i]
                val domainB = domainKeys[j]
                val listA = groupedByDomain[domainA] ?: emptyList()
                val listB = groupedByDomain[domainB] ?: emptyList()

                val windowMs = 86400000L * 2L // 48-hour window
                var crossDomainPairs = 0L
                listA.forEach { a ->
                    listB.forEach { b ->
                        if (abs(a.timestamp - b.timestamp) < windowMs) crossDomainPairs++
                    }
                }
                val totalPairs = listA.size.toLong() * listB.size
                if (crossDomainPairs > 0 && totalPairs > 0) {
                    // SYN-039: Normalize by total cross-pairs (listA.size.toLong() * listB.size), never by sum (listA + listB)
                    val pairFraction = (crossDomainPairs.toFloat() / totalPairs.toFloat()).coerceIn(0f, 1f)
                    correlations.add(
                        Correlation(
                            id = "${investigationId}_corr_anomaly_${domainA.name}_${domainB.name}",
                            investigationId = investigationId,
                            sourceA = listA.firstOrNull()?.sourceName ?: domainA.name,
                            sourceB = listB.firstOrNull()?.sourceName ?: domainB.name,
                            correlationType = CorrelationType.TEMPORAL,
                            strength = pairFraction,
                            description = "$crossDomainPairs/$totalPairs cross-domain anomaly pairs between ${domainA.name} and ${domainB.name} co-occurred within 48h (exploratory temporal coincidence; causality not established).",
                            causalityEstablished = false,
                            domains = listOf(domainA.name, domainB.name)
                        )
                    )
                }
            }
        }
        return correlations
    }

    private fun buildTemporalDescription(nameA: String, nameB: String, result: CoincidenceResult): String {
        val rawPct = String.format(Locale.US, "%.1f", result.pairFraction * 100f)
        val bgPct = String.format(Locale.US, "%.1f", result.expectedBackgroundFraction * 100f)
        return "${result.matchedPairs}/${result.totalPairs} observation pairs ($rawPct%, uniform-span background $bgPct%) between $nameA and $nameB occurred within ±72h. Temporal clustering above uniform baseline; causality not established."
    }

    private fun buildSpatialDescription(nameA: String, nameB: String, result: CoincidenceResult): String {
        val pct = String.format(Locale.US, "%.1f", result.pairFraction * 100f)
        return "${result.matchedPairs}/${result.totalPairs} geolocated WGS84 pairs ($pct%) between $nameA and $nameB occurred within 500 km. Spatial proximity only; causality not established."
    }
}
