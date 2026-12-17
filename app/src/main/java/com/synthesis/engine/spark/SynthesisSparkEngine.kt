package com.synthesis.engine.spark

import com.synthesis.domain.model.spark.SparkExecutionReport
import com.synthesis.domain.model.spark.SparkPartitionTelemetry
import com.synthesis.domain.model.spark.SparkPhaseUnit
import com.synthesis.domain.model.spark.SparkStageInfo
import com.synthesis.domain.model.xilon.MastPhotometryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * SYNTHESIS SPARK: Parallel In-Memory Photometric Analytics Engine.
 *
 * Operates exclusively on real ingested light-curve cadences (never synthesizes missing points):
 * - Upward-flare sigma-clipping (preserves genuine downward transit dips — SYN-167)
 * - Explicit phase-unit validation (HOURS vs ORBITAL_CYCLES — SYN-169)
 * - Adaptive phase-center & duration box fit at caller-supplied period (SYN-170, SYN-171)
 * - Relative depth (F_out - F_in) / F_out (SYN-172)
 * - Measured aggregation duration & concurrency factor (SYN-173, SYN-174)
 * - Clear separation of execution success vs transit detection (SYN-175)
 */
@Singleton
class SynthesisSparkEngine @Inject constructor() {

    suspend fun executeDistributedTransitSearch(
        ticId: String,
        points: List<MastPhotometryPoint>,
        nominalPeriodDays: Double? = null,
        phaseUnit: SparkPhaseUnit? = null
    ): SparkExecutionReport = coroutineScope {
        val totalStartNs = System.nanoTime()
        val stages = mutableListOf<SparkStageInfo>()

        val validPoints = points.filter { it.detrendedFlux.isFinite() && it.detrendedFlux > 0.0 && it.phase.isFinite() }
        if (validPoints.size < 20) {
            val durMs = ((System.nanoTime() - totalStartNs) / 1_000_000L).coerceAtLeast(1L)
            stages.add(
                SparkStageInfo(
                    stageNumber = 0,
                    stageName = "Input Validation",
                    durationMs = durMs,
                    description = "Insufficient real finite photometric cadences (${validPoints.size} < 20 minimum). No synthetic data generated."
                )
            )
            return@coroutineScope SparkExecutionReport(
                ticId = ticId,
                totalCadences = validPoints.size,
                partitionCount = 0,
                throughputCadencesPerSec = 0.0,
                executionDurationMs = durMs,
                speedupFactor = 1.0,
                bestPeriodDays = nominalPeriodDays ?: 0.0,
                transitDepthPpm = 0.0,
                signalToNoise = 0.0,
                transitDurationHours = 0.0,
                stages = stages,
                partitions = emptyList(),
                isDistributedSuccess = false,
                isTransitDetected = false
            )
        }

        val totalCadences = validPoints.size
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val partitionCount = minOf(cores.coerceIn(1, 8), (totalCadences / 10).coerceAtLeast(1))

        // Stage 0: Partitioning real cadences
        val stage0Start = System.nanoTime()
        val chunkSize = ceil(totalCadences.toDouble() / partitionCount).toInt().coerceAtLeast(1)
        val rawPartitions = validPoints.chunked(chunkSize)
        val stage0Ms = ((System.nanoTime() - stage0Start) / 1_000_000L).coerceAtLeast(1L)
        stages.add(
            SparkStageInfo(
                stageNumber = 0,
                stageName = "Partitioning Real Photometry",
                durationMs = stage0Ms,
                description = "Partitioned $totalCadences real cadences across ${rawPartitions.size} worker partitions."
            )
        )

        // Stage 1: Upward-flare sigma-clipping ONLY (SYN-167: do NOT clip real downward transit dips;
        // SYN-168: never silently re-inject rejected points if a partition empties)
        val stage1Start = System.nanoTime()
        val stage1Results = rawPartitions.mapIndexed { idx, chunk ->
            async(Dispatchers.Default) {
                val workerStartNs = System.nanoTime()
                val sorted = chunk.map { it.detrendedFlux }.sorted()
                val median = sorted[sorted.size / 2]
                val mad = sorted.map { abs(it - median) }.sorted().let { it[it.size / 2] }
                val robustSigma = (1.4826 * mad).coerceAtLeast(1e-6)
                // Clip only extreme upward cosmic-ray flares (> median + 5*sigma); preserve ALL positive physical dips
                val upperCutoff = median + 5.0 * robustSigma

                var rejected = 0
                val filtered = chunk.filter { pt ->
                    val keep = pt.detrendedFlux > 0.0 && pt.detrendedFlux <= upperCutoff
                    if (!keep) rejected++
                    keep
                }

                val cleanRms = if (filtered.size >= 2) {
                    val cleanMean = filtered.map { it.detrendedFlux }.average()
                    sqrt(filtered.map { (it.detrendedFlux - cleanMean).pow(2) }.sum() / (filtered.size - 1)).coerceAtLeast(1e-6)
                } else {
                    Double.NaN
                }
                val workerNs = (System.nanoTime() - workerStartNs).coerceAtLeast(1L)

                Triple(
                    SparkPartitionTelemetry(
                        partitionId = idx,
                        cadenceCount = filtered.size,
                        localRmsNoise = if (cleanRms.isFinite()) cleanRms else 0.0,
                        outliersRejected = rejected
                    ),
                    filtered,
                    workerNs
                )
            }
        }.awaitAll()

        val stage1WorkerNs = stage1Results.sumOf { it.third }
        val cleanedPartitions = stage1Results.map { it.first to it.second }
        val totalRemaining = cleanedPartitions.sumOf { it.second.size }
        val stage1Ms = ((System.nanoTime() - stage1Start) / 1_000_000L).coerceAtLeast(1L)
        val partitionTelemetry = cleanedPartitions.map { it.first }
        stages.add(
            SparkStageInfo(
                stageNumber = 1,
                stageName = "Upward-Flare MAD Filtering",
                durationMs = stage1Ms,
                description = "Clipped ${partitionTelemetry.sumOf { it.outliersRejected }} upward flares across ${rawPartitions.size} partitions; retained $totalRemaining cadences."
            )
        )

        if (totalRemaining < 10) {
            val durMs = ((System.nanoTime() - totalStartNs) / 1_000_000L).coerceAtLeast(1L)
            return@coroutineScope SparkExecutionReport(
                ticId = ticId,
                totalCadences = totalCadences,
                partitionCount = rawPartitions.size,
                throughputCadencesPerSec = 0.0,
                executionDurationMs = durMs,
                speedupFactor = 1.0,
                bestPeriodDays = 0.0,
                transitDepthPpm = 0.0,
                signalToNoise = 0.0,
                transitDurationHours = 0.0,
                stages = stages,
                partitions = partitionTelemetry,
                isDistributedSuccess = false,
                isTransitDetected = false
            )
        }

        // Stage 2: Explicit Phase Unit & Folding (SYN-169)
        val stage2Start = System.nanoTime()
        val realPeriodDays = nominalPeriodDays?.takeIf { it.isFinite() && it > 0.0 }
        val resolvedPhaseUnit = phaseUnit ?: if (validPoints.any { abs(it.phase) > 1.0 }) {
            SparkPhaseUnit.HOURS
        } else {
            SparkPhaseUnit.ORBITAL_CYCLES
        }
        val isPhaseInHours = resolvedPhaseUnit == SparkPhaseUnit.HOURS

        if (isPhaseInHours && realPeriodDays == null) {
            val durMs = ((System.nanoTime() - totalStartNs) / 1_000_000L).coerceAtLeast(1L)
            stages.add(
                SparkStageInfo(
                    stageNumber = 2,
                    stageName = "Phase Folding Validation",
                    durationMs = durMs,
                    description = "Orbital period is missing; cannot fold HOURS-indexed light curve without assuming a fake period."
                )
            )
            return@coroutineScope SparkExecutionReport(
                ticId = ticId,
                totalCadences = totalCadences,
                partitionCount = rawPartitions.size,
                throughputCadencesPerSec = 0.0,
                executionDurationMs = durMs,
                speedupFactor = 1.0,
                bestPeriodDays = 0.0,
                transitDepthPpm = 0.0,
                signalToNoise = 0.0,
                transitDurationHours = 0.0,
                stages = stages,
                partitions = partitionTelemetry,
                isDistributedSuccess = false,
                isTransitDetected = false,
                phaseUnitUsed = resolvedPhaseUnit
            )
        }

        val stage2Results = cleanedPartitions.map { (_, chunk) ->
            async(Dispatchers.Default) {
                val workerStartNs = System.nanoTime()
                val mapped = chunk.map { pt ->
                    val normPhase = if (isPhaseInHours && realPeriodDays != null) {
                        var frac = (pt.phase / (realPeriodDays * 24.0)) % 1.0
                        if (frac > 0.5) frac -= 1.0
                        if (frac < -0.5) frac += 1.0
                        frac
                    } else {
                        var frac = pt.phase % 1.0
                        if (frac > 0.5) frac -= 1.0
                        if (frac < -0.5) frac += 1.0
                        frac
                    }
                    pt.copy(phase = normPhase)
                }
                mapped to (System.nanoTime() - workerStartNs).coerceAtLeast(1L)
            }
        }.awaitAll()
        val stage2WorkerNs = stage2Results.sumOf { it.second }
        val foldedPoints = stage2Results.flatMap { it.first }

        val stage2Ms = ((System.nanoTime() - stage2Start) / 1_000_000L).coerceAtLeast(1L)
        stages.add(
            SparkStageInfo(
                stageNumber = 2,
                stageName = "Phase Folding (${resolvedPhaseUnit.name})",
                durationMs = stage2Ms,
                description = if (realPeriodDays != null) {
                    "Folded ${foldedPoints.size} cadences at caller-supplied P = ${String.format(Locale.US, "%.4f", realPeriodDays)} d."
                } else {
                    "Normalized ${foldedPoints.size} pre-folded cadences (unit=${resolvedPhaseUnit.name})."
                }
            )
        )

        // Stage 3: Adaptive Phase-Center & Duration Box Fit at Supplied Period (SYN-170, SYN-171, SYN-172)
        val stage3Start = System.nanoTime()
        val sortedPhases = foldedPoints.map { it.phase }.sorted()
        val medianSpacing = if (sortedPhases.size >= 3) {
            val diffs = (1 until sortedPhases.size).map { sortedPhases[it] - sortedPhases[it - 1] }.filter { it > 1e-6 }.sorted()
            if (diffs.isNotEmpty()) diffs[diffs.size / 2] else 0.005
        } else 0.005
        val minQ = maxOf(0.002, 2.5 * medianSpacing).coerceAtMost(0.05)
        val durationFractions = listOf(minQ, 0.005, 0.01, 0.015, 0.02, 0.03, 0.04, 0.06, 0.08, 0.12)
            .filter { it >= minQ * 0.99 }
            .distinct()
            .sorted()

        data class BlsTrial(
            val snr: Double,
            val relativeDepthFrac: Double,
            val durationFrac: Double,
            val centerPhase: Double
        )

        val stage3Results = durationFractions.map { q ->
            async(Dispatchers.Default) {
                val workerStartNs = System.nanoTime()
                var localBest = BlsTrial(0.0, 0.0, 0.0, 0.0)
                val halfQ = q * 0.5
                // SYN-171: Adaptive phase step <= q/2 so narrow transits are never missed
                val step = (q * 0.5).coerceIn(0.002, 0.02)
                val nSteps = ceil(1.0 / step).toInt().coerceAtLeast(10)
                for (s in 0 until nSteps) {
                    val center = -0.5 + (s.toDouble() / nSteps.toDouble())
                    var sumIn = 0.0
                    var nIn = 0
                    var sumOut = 0.0
                    var nOut = 0
                    for (pt in foldedPoints) {
                        var dPhi = abs(pt.phase - center)
                        if (dPhi > 0.5) dPhi = 1.0 - dPhi
                        if (dPhi <= halfQ) {
                            sumIn += pt.detrendedFlux
                            nIn++
                        } else {
                            sumOut += pt.detrendedFlux
                            nOut++
                        }
                    }
                    if (nIn < 3 || nOut < 5) continue
                    val meanIn = sumIn / nIn
                    val meanOut = sumOut / nOut
                    if (meanOut <= 0.0) continue
                    val rawDrop = meanOut - meanIn
                    if (rawDrop <= 0.0) continue
                    // SYN-172: Normalize depth strictly by out-of-transit reference flux (F_out - F_in) / F_out
                    val relativeDepth = rawDrop / meanOut

                    var varSum = 0.0
                    for (pt in foldedPoints) {
                        var dPhi = abs(pt.phase - center)
                        if (dPhi > 0.5) dPhi = 1.0 - dPhi
                        if (dPhi > halfQ) {
                            val diff = pt.detrendedFlux - meanOut
                            varSum += diff * diff
                        }
                    }
                    val rmsOut = sqrt(varSum / (nOut - 1).toDouble())
                    if (!rmsOut.isFinite() || rmsOut <= 0.0) continue
                    val snr = rawDrop / (rmsOut * sqrt(1.0 / nIn + 1.0 / nOut))
                    if (snr.isFinite() && snr > localBest.snr) {
                        localBest = BlsTrial(snr, relativeDepth, q, center)
                    }
                }
                localBest to (System.nanoTime() - workerStartNs).coerceAtLeast(1L)
            }
        }.awaitAll()
        val stage3WorkerNs = stage3Results.sumOf { it.second }
        val bestTrial = stage3Results.map { it.first }.maxByOrNull { it.snr } ?: BlsTrial(0.0, 0.0, 0.0, 0.0)

        val stage3Ms = ((System.nanoTime() - stage3Start) / 1_000_000L).coerceAtLeast(1L)
        stages.add(
            SparkStageInfo(
                stageNumber = 3,
                stageName = "Parallel Phase/Duration Box Fit",
                durationMs = stage3Ms,
                description = "Evaluated adaptive (q, φ₀) box models at supplied period; peak SNR = ${String.format(Locale.US, "%.2f", bestTrial.snr)} σ."
            )
        )

        // Stage 4: Measure real aggregation duration (SYN-174) and separate execution success from transit detection (SYN-175)
        val stage4Start = System.nanoTime()
        val detected = bestTrial.snr >= 7.1 && bestTrial.relativeDepthFrac > 0.0
        val measuredDepthPpm = if (detected) bestTrial.relativeDepthFrac * 1_000_000.0 else 0.0
        val measuredDurationHours = if (detected && realPeriodDays != null) bestTrial.durationFrac * realPeriodDays * 24.0 else 0.0

        val totalWallNs = (System.nanoTime() - totalStartNs).coerceAtLeast(100_000L)
        val totalElapsedSec = totalWallNs / 1_000_000_000.0
        val totalDurationMs = (totalElapsedSec * 1000.0).toLong().coerceAtLeast(1L)
        val realThroughput = totalCadences.toDouble() / totalElapsedSec
        // SYN-173: Concurrency factor (worker time / wall time), NOT benchmarked serial speedup
        val totalWorkerNs = (stage0Ms * 1_000_000L) + stage1WorkerNs + stage2WorkerNs + stage3WorkerNs
        val concurrencyFactor = (totalWorkerNs.toDouble() / totalWallNs.toDouble()).coerceIn(1.0, cores.toDouble())
        val stage4Ms = ((System.nanoTime() - stage4Start) / 1_000_000L)

        stages.add(
            SparkStageInfo(
                stageNumber = 4,
                stageName = "Map-Reduce Aggregation",
                durationMs = stage4Ms,
                description = "Reduced ${partitionTelemetry.size} partitions: detected=$detected, depth=${String.format(Locale.US, "%.1f", measuredDepthPpm)} ppm, throughput=${realThroughput.toLong()} cadences/s, concurrencyFactor=${String.format(Locale.US, "%.2f", concurrencyFactor)}x."
            )
        )

        SparkExecutionReport(
            ticId = ticId,
            totalCadences = totalCadences,
            partitionCount = rawPartitions.size,
            throughputCadencesPerSec = realThroughput,
            executionDurationMs = totalDurationMs,
            speedupFactor = concurrencyFactor,
            bestPeriodDays = realPeriodDays ?: 0.0,
            transitDepthPpm = measuredDepthPpm,
            signalToNoise = if (detected) bestTrial.snr else 0.0,
            transitDurationHours = measuredDurationHours,
            stages = stages,
            partitions = partitionTelemetry,
            isDistributedSuccess = true,
            isTransitDetected = detected,
            concurrencyFactor = concurrencyFactor,
            suppliedFoldingPeriodDays = realPeriodDays,
            phaseUnitUsed = resolvedPhaseUnit
        )
    }
}
