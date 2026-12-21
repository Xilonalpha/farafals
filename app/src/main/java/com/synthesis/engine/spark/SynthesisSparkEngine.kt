package com.synthesis.engine.spark

import com.synthesis.domain.model.spark.SparkExecutionReport
import com.synthesis.domain.model.spark.SparkBoxEstimate
import com.synthesis.domain.model.spark.SparkFitStatus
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
            fun unavailable(count: Int, status: SparkFitStatus) = SparkExecutionReport(
                ticId, count, 0, 0.0, elapsedMs(), 0.0, period, emptyList(), unit,
                series.provenance, status, box = null
            )
            if (period == null) return@withContext unavailable(0, SparkFitStatus.PERIOD_UNAVAILABLE)
            val scale = if (unit == SparkPhaseUnit.HOURS) period * 24.0 else 1.0
            val points = ArrayList<Point>(series.points.size)
            for ((i, pt) in series.points.withIndex()) {
                if ((i and 1023) == 0) ensureActive()
                val flux = 1.0 + pt.detrendedFlux // Verified DVT residual, not e-/s.
                val phase = phaseCycle(pt.phase / scale)
                if (flux.isFinite() && flux > 0.0 && phase.isFinite()) points.add(Point(phase, flux))
            }
            if (points.size < 20) return@withContext unavailable(points.size, SparkFitStatus.NOT_ENOUGH_VALID_CADENCES)
            points.sortBy { it.phase }
            ensureActive()
            val n = points.size
            val fluxOrigin = points.sumOf { it.flux } / n
            val sums = DoubleArray(n + 1)
            val squares = DoubleArray(n + 1)
            val gaps = DoubleArray(n - 1)
            var gapCount = 0
            // A virtual circular order covers three periods, but the prefix moments only
            // need one period in memory. Long virtual indexes avoid 3*n integer overflow.
            fun momentAt(moment: DoubleArray, index: Long): Double =
                (index / n) * moment[n] + moment[(index % n).toInt()]
            fun bound(x: Double, upper: Boolean): Long {
                var lo = 0L
                var hi = 3L * n
                while (lo < hi) {
                    val mid = (lo + hi) ushr 1
                    val phase = points[(mid % n).toInt()].phase + (mid / n - 1)
                    if (phase < x || (upper && phase == x)) lo = mid + 1 else hi = mid
                }
                return lo
            }
            for (i in points.indices) {
                if ((i and 1023) == 0) ensureActive()
                val f = points[i].flux - fluxOrigin
                sums[i + 1] = sums[i] + f
                squares[i + 1] = squares[i] + f * f
                if (i > 0) {
                    val gap = points[i].phase - points[i - 1].phase
                    if (gap > 1e-6) gaps[gapCount++] = gap
                }
            }
            val total = sums[n]
            val totalSquares = squares[n]
            java.util.Arrays.sort(gaps, 0, gapCount)
            ensureActive()
            val medianSpacing = if (gapCount == 0) 0.005 else gaps[gapCount / 2]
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
                            val first = bound(center - width / 2.0, upper = false)
                            val end = bound(center + width / 2.0, upper = true)
                            val nIn = (end - first).toInt()
                            val nOut = n - nIn
                            if (nIn < 3 || nOut < 5) continue
                            val sumIn = momentAt(sums, end) - momentAt(sums, first)
                            val sumOut = total - sumIn
                            val meanIn = sumIn / nIn
                            val meanOut = sumOut / nOut
                            val baseline = fluxOrigin + meanOut
                            val drop = meanOut - meanIn
                            if (drop <= 0.0 || baseline <= 0.0) continue
                            val outSquares = totalSquares - (momentAt(squares, end) - momentAt(squares, first))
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
            val box = peak?.let { SparkBoxEstimate(it.center, it.depth * 1e6, it.snr, it.width * period * 24.0) }
            SparkExecutionReport(
                ticId, n, workers.size, n * 1000.0 / elapsed, elapsed, concurrency, period,
                listOf(
                    SparkStageInfo(0, "Full folded series", prepared, "Analyzed $n valid folded residuals in ${unit.name}."),
                    SparkStageInfo(1, "Fixed-period boxes", (gridNs / 1_000_000L).coerceAtLeast(1L),
                        "Empirical white-noise score maximized over phase and duration; no calibrated significance.")
                ), unit, series.provenance,
                if (box == null) SparkFitStatus.NO_ESTIMABLE_BOX else SparkFitStatus.AVAILABLE, box,
            )
        }

    private fun phaseCycle(x: Double): Double {
        val wrapped = Math.IEEEremainder(x, 1.0)
        return if (wrapped == 0.5) -0.5 else wrapped
    }

}
