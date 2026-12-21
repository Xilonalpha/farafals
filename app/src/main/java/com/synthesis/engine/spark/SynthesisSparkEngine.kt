package com.synthesis.engine.spark

import com.synthesis.domain.model.spark.SparkExecutionReport
import com.synthesis.domain.model.spark.SparkPhaseUnit
import com.synthesis.domain.model.spark.SparkStageInfo
import com.synthesis.domain.model.xilon.PhaseUnit
import com.synthesis.domain.model.xilon.XilonFoldedPhotometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Exploratory box fit at an already supplied ephemeris. It does NOT estimate the period,
 * run TLS, infer a false-alarm probability, or treat phase-adjacent rows as a time series.
 */
@Singleton
class SynthesisSparkEngine @Inject constructor() {
    private data class Point(val phase: Double, val flux: Double)
    private data class Trial(val snr: Double, val depth: Double, val width: Double, val center: Double)
    private data class Worker(val best: Trial?, val nanos: Long)

    suspend fun fitFolded(ticId: String, series: XilonFoldedPhotometry): SparkExecutionReport =
        withContext(Dispatchers.Default) {
            require(series.provenance == null || series.provenance.tic == ticId)
            val begin = System.nanoTime()
            val period = series.periodDays?.takeIf { it.isFinite() && it > 0.0 && (24.0 * it).isFinite() }
            val unit = when (series.phaseUnit) {
                PhaseUnit.ORBITAL_PHASE -> SparkPhaseUnit.ORBITAL_CYCLES
                PhaseUnit.HOURS_FROM_MID_TRANSIT -> SparkPhaseUnit.HOURS
                PhaseUnit.UNKNOWN -> error("SPARK phase unit not verified")
            }
            fun elapsedMs() = ((System.nanoTime() - begin) / 1_000_000L).coerceAtLeast(1L)
            fun unavailable(count: Int) = SparkExecutionReport(
                ticId, count, 0, 0.0, elapsedMs(), 0.0, period ?: 0.0,
                0.0, 0.0, 0.0, emptyList(), emptyList(), false,
                isTransitDetected = false, phaseUnitUsed = unit, provenance = series.provenance
            )
            if (period == null) return@withContext unavailable(series.points.size)
            val scale = if (unit == SparkPhaseUnit.HOURS) period * 24.0 else 1.0
            val points = ArrayList<Point>(series.points.size)
            for ((i, pt) in series.points.withIndex()) {
                if ((i and 1023) == 0) ensureActive()
                val flux = 1.0 + pt.detrendedFlux // Verified DVT residual, not e-/s.
                val phase = phaseCycle(pt.phase / scale)
                if (flux.isFinite() && flux > 0.0 && phase.isFinite()) points.add(Point(phase, flux))
            }
            if (points.size < 20) return@withContext unavailable(points.size)
            points.sortBy { it.phase }
            ensureActive()
            val n = points.size
            val fluxOrigin = points.sumOf { it.flux } / n
            val values = DoubleArray(n * 3)
            val sums = DoubleArray(values.size + 1)
            val squares = DoubleArray(values.size + 1)
            // Three ordered periods make every circular box one contiguous range.
            // Center values before forming prefix moments to avoid subtracting O(n) unit flux terms.
            for (i in values.indices) {
                if ((i and 1023) == 0) ensureActive()
                val p = points[i % n]
                val f = p.flux - fluxOrigin
                values[i] = p.phase + (i / n - 1)
                sums[i + 1] = sums[i] + f
                squares[i + 1] = squares[i] + f * f
            }
            val total = sums[n]
            val totalSquares = squares[n]
            val gaps = (1 until n).map { points[it].phase - points[it - 1].phase }.filter { it > 1e-6 }.sorted()
            val medianSpacing = gaps.getOrNull(gaps.size / 2) ?: 0.005
            val minQ = maxOf(0.002, 2.5 * medianSpacing).coerceAtMost(0.05)
            val widths = listOf(minQ, 0.005, 0.01, 0.015, 0.02, 0.03, 0.04, 0.06, 0.08, 0.12)
                .filter { it >= minQ * 0.99 }.distinct().sorted()
            val prepared = elapsedMs()
            val gridStart = System.nanoTime()
            val workers = coroutineScope {
                widths.map { width ->
                    async {
                        val start = System.nanoTime()
                        val steps = ceil(1.0 / (width * 0.5).coerceIn(0.002, 0.02)).toInt().coerceAtLeast(10)
                        var best: Trial? = null
                        for (i in 0 until steps) {
                            if ((i and 31) == 0) ensureActive()
                            val center = -0.5 + i.toDouble() / steps
                            val first = bound(values, center - width / 2.0, upper = false)
                            val end = bound(values, center + width / 2.0, upper = true)
                            val nIn = end - first
                            val nOut = n - nIn
                            if (nIn < 3 || nOut < 5) continue
                            val sumIn = sums[end] - sums[first]
                            val sumOut = total - sumIn
                            val meanIn = sumIn / nIn
                            val meanOut = sumOut / nOut
                            val baseline = fluxOrigin + meanOut
                            val drop = meanOut - meanIn
                            if (drop <= 0.0 || baseline <= 0.0) continue
                            val outSquares = totalSquares - (squares[end] - squares[first])
                            val rms = sqrt((outSquares - sumOut * meanOut) / (nOut - 1))
                            if (!rms.isFinite() || rms <= 0.0) continue
                            val snr = drop / (rms * sqrt(1.0 / nIn + 1.0 / nOut))
                            if (snr.isFinite() && snr > (best?.snr ?: 0.0)) {
                                best = Trial(snr, drop / baseline, width, center)
                            }
                        }
                        Worker(best, System.nanoTime() - start)
                    }
                }.awaitAll()
            }
            val peak = workers.mapNotNull { it.best }.maxByOrNull { it.snr }
            val gridNs = (System.nanoTime() - gridStart).coerceAtLeast(1L)
            val concurrency = workers.sumOf { it.nanos }.toDouble() / gridNs
            val elapsed = elapsedMs()
            SparkExecutionReport(
                ticId, n, workers.size, n * 1000.0 / elapsed, elapsed, concurrency, period,
                (peak?.depth ?: 0.0) * 1e6, peak?.snr ?: 0.0, (peak?.width ?: 0.0) * period * 24.0,
                listOf(
                    SparkStageInfo(0, "Full DVT series", prepared, "Analyzed $n valid folded residuals in ${unit.name}."),
                    SparkStageInfo(1, "Fixed-period boxes", (gridNs / 1_000_000L).coerceAtLeast(1L),
                        "Empirical white-noise score maximized over phase and duration; no calibrated significance.")
                ), emptyList(), true, isTransitDetected = false, phaseUnitUsed = unit,
                provenance = series.provenance, fittedCenterCycles = peak?.center
            )
        }

    private fun phaseCycle(x: Double): Double {
        val wrapped = Math.IEEEremainder(x, 1.0)
        return if (wrapped == 0.5) -0.5 else wrapped
    }

    private fun bound(xs: DoubleArray, x: Double, upper: Boolean): Int {
        var lo = 0
        var hi = xs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (xs[mid] < x || (upper && xs[mid] == x)) lo = mid + 1 else hi = mid
        }
        return lo
    }
}
