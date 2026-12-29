package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.domain.model.exoplanet.ExpectedTransitWindow
import com.synthesis.domain.model.exoplanet.TransitContactCoverage
import com.synthesis.domain.model.exoplanet.PeriodicTransitDetectionResult
import com.synthesis.domain.model.exoplanet.PhotometricTimeScale
import com.synthesis.domain.model.exoplanet.TransitDetectionClass
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Real Box-fitting Least Squares (BLS) & Matched-Filter Periodic Transit Analysis Engine.
 * SYN-202..212:
 * - Propagates per-sample fluxError via inverse-variance weighting when available (else empirical MAD)
 * - Strictly validates caller-supplied min/max period bounds
 * - Adaptive frequency & phase grid
 * - Relative transit depth normalized by out-of-transit mean: (meanOut - meanIn) / meanOut
 * - Requires >= 2 dipped cadences in EACH of >= 2 distinct orbital epochs (rejects two isolated 1-point outliers)
 * - Segments single-dip search windows across observational time gaps
 * - Explicit timeScale metadata (never infers BJD_TDB purely from magnitude > 2,400,000)
 * - Separates periodic candidate detection (isPeriodicCandidate) from astrophysical confirmation
 * - Accurate DOF for flat null model (N - 1) and returns NaN/null chiSquaredNu when insufficient data.
 */
@Singleton
class PeriodicTransitAnalysisEngine @Inject constructor() {

    fun analyzePeriodicity(fluxes: List<Double>): PeriodicTransitDetectionResult {
        val valid = fluxes.filter { it.isFinite() && it > 0.0 }
        if (valid.size < 10) {
            return emptyResult(valid.size)
        }

        val sorted = valid.sorted()
        val median = sorted[sorted.size / 2]
        val normalized = valid.map { it / median }
        val absDevs = normalized.map { abs(it - 1.0) }.sorted()
        val rawMad = 1.4826 * absDevs[absDevs.size / 2]
        if (!rawMad.isFinite() || rawMad <= 0.0) return emptyResult(valid.size, "NO_ESTIMABLE_NOISE")
        val sigmaMad = rawMad
        val sigmas = List(normalized.size) { sigmaMad }

        val singleEvent = detectSingleBoxDip(normalized, sigmas, times = null)
        if (singleEvent == null || singleEvent.snr < 7.1 || singleEvent.relativeDepth <= 0.0) {
            val flatChi2 = computeFlatChiSquaredNu(normalized, sigmas, fittedParams = 1)
            return PeriodicTransitDetectionResult(
                detectedPeriodDays = 0.0,
                detectedPeriodDaysNullable = null,
                transitDepthPpm = 0.0,
                transitDurationHours = 0.0,
                signalToNoiseRatio = 0.0,
                isTransitConfirmed = false,
                isSingleEventDetected = false,
                isPeriodicCandidate = false,
                distinctTransitEpochsCount = 0,
                detectionClass = TransitDetectionClass.NONE,
                bestFitEpochBjd = 0.0,
                bestFitEpochBjdNullable = null,
                chiSquaredNu = flatChi2,
                chiSquaredNuNullable = flatChi2.takeIf { it.isFinite() },
                phaseFoldedPointsCount = normalized.size,
                timeScaleNote = "INDEX_ONLY_NO_TIMESTAMPS",
                singleEventCoverage = "INDEX_ONLY",
                noiseModelNote = "EMPIRICAL_MAD",
                isAstrophysicallyConfirmed = false
            )
        }

        val chi2Nu = computeBoxChiSquaredNu(normalized.subList(singleEvent.segmentStart, singleEvent.segmentEndExclusive),
            sigmas.subList(singleEvent.segmentStart, singleEvent.segmentEndExclusive),
            singleEvent.centerIdx - singleEvent.segmentStart, singleEvent.width, singleEvent.relativeDepth, singleEvent.meanOut)
        return PeriodicTransitDetectionResult(
            detectedPeriodDays = 0.0,
            detectedPeriodDaysNullable = null,
            transitDepthPpm = singleEvent.relativeDepth * 1e6,
            transitDurationHours = 0.0,
            signalToNoiseRatio = singleEvent.snr,
            isTransitConfirmed = false,
            isSingleEventDetected = true,
            isPeriodicCandidate = false,
            distinctTransitEpochsCount = 1,
            detectionClass = TransitDetectionClass.SINGLE_EVENT_DIP,
            bestFitEpochBjd = 0.0,
            bestFitEpochBjdNullable = null,
            chiSquaredNu = chi2Nu,
            chiSquaredNuNullable = chi2Nu.takeIf { it.isFinite() },
            phaseFoldedPointsCount = normalized.size,
            timeScaleNote = "INDEX_ONLY_NO_TIMESTAMPS",
            singleEventCoverage = "INDEX_ONLY",
            noiseModelNote = "EMPIRICAL_MAD",
            isAstrophysicallyConfirmed = false
        )
    }

    /** The expected window is assessed only AFTER the unchanged blind search.
     * It never seeds a period, epoch, duration, score, or candidate gate.
     */
    fun analyzeSamplesWithExpectedWindow(
        samples: List<FramePhotometrySample>,
        expected: ExpectedTransitWindow,
        timeScale: PhotometricTimeScale,
        minPeriodDays: Double? = null,
        maxPeriodDays: Double? = null
    ): PeriodicTransitDetectionResult = analyzeSamples(samples, minPeriodDays, maxPeriodDays,
        timeScale = timeScale).copy(contactCoverage = assessExpectedContactCoverage(samples, expected, timeScale))

    /** Sampled coverage is conditional on independently supplied model contacts.
     * Require observed samples on both sides, inside the expected interval,
     * and no unsupported gap spanning it. Without a trusted window and
     * declared cadence requirement, coverage is not identifiable from a box.
     */
    fun assessExpectedContactCoverage(
        samples: List<FramePhotometrySample>,
        expected: ExpectedTransitWindow,
        timeScale: PhotometricTimeScale
    ): TransitContactCoverage {
        if (timeScale != expected.timeScale || timeScale !in setOf(PhotometricTimeScale.BJD_TDB, PhotometricTimeScale.JD_TT_APPROX) ||
            !expected.ingress.isFinite() || !expected.egress.isFinite() ||
            expected.ingress <= 2_400_000.0 || expected.egress <= expected.ingress ||
            !expected.maximumGapDays.isFinite() || expected.maximumGapDays <= 0.0) return TransitContactCoverage.UNVERIFIED
        val times = samples.filter { it.hasAbsoluteEpoch && it.bjd.isFinite() && it.bjd > 2_400_000.0 &&
            it.relativeFlux.isFinite() && it.relativeFlux > 0.0 }.map { it.bjd }.distinct().sorted()
        if (times.isEmpty()) return TransitContactCoverage.UNVERIFIED
        if (times.last() < expected.ingress || times.first() > expected.egress)
            return TransitContactCoverage.OUTSIDE_EXPECTED_WINDOW
        val firstIn = times.indexOfFirst { it >= expected.ingress && it <= expected.egress }
        val lastIn = times.indexOfLast { it >= expected.ingress && it <= expected.egress }
        if (firstIn < 0 || lastIn < firstIn) return TransitContactCoverage.OUTSIDE_EXPECTED_WINDOW
        if (firstIn < 3 || times.lastIndex-lastIn < 3 || lastIn-firstIn+1 < 3)
            return TransitContactCoverage.PARTIAL_EXPECTED_WINDOW
        // The required local flanks and the contact interval must all be sampled;
        // a gap cannot be bridged by timestamps from a later observing segment.
        for (i in firstIn-3 until lastIn+3) {
            if (times[i+1]-times[i] > expected.maximumGapDays + 2.0*Math.ulp(times[i+1]))
                return TransitContactCoverage.PARTIAL_EXPECTED_WINDOW
        }
        return TransitContactCoverage.EXPECTED_WINDOW_SAMPLED
    }

    fun analyzeSamples(
        samples: List<FramePhotometrySample>,
        minPeriodDays: Double? = null,
        maxPeriodDays: Double? = null,
        hostStarRadiusSolar: Double? = null,
        hostStarMassSolar: Double? = null,
        hostStarTeffK: Double? = null,
        timeScale: PhotometricTimeScale? = null
    ): PeriodicTransitDetectionResult {
        val valid = samples.filter { it.relativeFlux.isFinite() && it.relativeFlux > 0.0 && it.bjd.isFinite() }
            .sortedBy { it.bjd }
            .distinctBy { it.bjd }
        if (valid.size < 10) {
            return emptyResult(valid.size)
        }

        // SYN-204: Strict finite positive validation on caller-supplied period bounds
        if (minPeriodDays != null && (!minPeriodDays.isFinite() || minPeriodDays <= 0.0)) {
            throw IllegalArgumentException("minPeriodDays must be finite and > 0 (got $minPeriodDays)")
        }
        val pMin = minPeriodDays ?: 0.5
        if (maxPeriodDays != null && (!maxPeriodDays.isFinite() || maxPeriodDays <= pMin)) {
            throw IllegalArgumentException(
                "Invalid period range: maxPeriodDays ($maxPeriodDays) must be finite and > minPeriodDays ($pMin)"
            )
        }

        val times = valid.map { it.bjd }
        val rawFluxes = valid.map { it.relativeFlux }
        val medianFlux = rawFluxes.sorted()[rawFluxes.size / 2]
        val fluxes = rawFluxes.map { it / medianFlux }

        val absDevs = fluxes.map { abs(it - 1.0) }.sorted()
        val rawMad = 1.4826 * absDevs[absDevs.size / 2]
        val sigmaMad = rawMad

        // SYN-202: Propagate positive finite fluxError when available via inverse-variance weights
        val hasMeasuredErrors = valid.all { it.fluxError.isFinite() && it.fluxError > 0.0 }
        if (!hasMeasuredErrors && (!sigmaMad.isFinite() || sigmaMad <= 0.0)) return emptyResult(valid.size, "NO_ESTIMABLE_NOISE")
        val sigmas = valid.map { s ->
            if (hasMeasuredErrors) {
                s.fluxError / medianFlux
            } else {
                sigmaMad
            }
        }
        if (sigmas.any { !it.isFinite() || it <= 0.0 || !(1.0 / (it * it)).isFinite() || 1.0 / (it * it) <= 0.0 }) return emptyResult(valid.size, "INVALID_NOISE_WEIGHTS")
        val weights = sigmas.map { s -> 1.0 / (s * s) }
        val noiseNote = when {
            hasMeasuredErrors -> "WEIGHTED_FLUX_ERROR"
            valid.any { it.fluxError.isFinite() && it.fluxError > 0.0 } -> "EMPIRICAL_MAD_INCOMPLETE_ERRORS"
            else -> "EMPIRICAL_MAD"
        }

        // SYN-208: Never assume BJD_TDB solely from timestamp magnitude > 2,400,000
        val resolvedScaleNote = timeScale?.label ?: "UNVERIFIED_INPUT_TIME_SCALE"

        val tMin = times.first()
        val tMax = times.last()
        val baselineDays = (tMax - tMin).coerceAtLeast(0.0)

        if (baselineDays < 0.5) {
            return buildSingleEventOrNoneResult(fluxes, sigmas, times, valid.size, resolvedScaleNote, noiseNote)
        }

        val pMax = if (maxPeriodDays != null) {
            maxPeriodDays
        } else {
            val defaultMax = baselineDays / 1.8
            if (defaultMax <= pMin) {
                return buildSingleEventOrNoneResult(fluxes, sigmas, times, valid.size, resolvedScaleNote, noiseNote)
            }
            defaultMax
        }

        // SYN-205: Adaptive frequency grid based on baseline and minimum transit width
        val fMin = 1.0 / pMax
        val fMax = 1.0 / pMin
        val dfIdeal = (0.015 / baselineDays.coerceAtLeast(1.0)).coerceAtLeast(1e-5)
        val numPeriodSteps = ceil((fMax - fMin) / dfIdeal).toInt().coerceIn(120, 1200)
        val phaseBins = 80
        val binWeightedSum = DoubleArray(phaseBins)
        val binWeightSum = DoubleArray(phaseBins)
        val binCount = IntArray(phaseBins)
        val pointBin = IntArray(valid.size)

        var bestPeriod = 0.0
        var bestSnr = 0.0
        var bestRelDepth = 0.0
        var bestMeanOut = 1.0
        var bestDurHours = 0.0
        var bestEpoch = 0.0
        var bestPhaseCenter = 0.0
        var bestHalfWidthPhase = 0.02
        var bestDistinctEpochs = 0

        val totalWeightedFlux = fluxes.indices.sumOf { weights[it] * fluxes[it] }
        val totalWeight = weights.sum()
        val epochCadenceCounts = HashMap<Int, Int>(16)

        for (pIdx in 0..numPeriodSteps) {
            val frac = pIdx.toDouble() / numPeriodSteps.toDouble()
            val freq = fMin + frac * (fMax - fMin)
            val period = (1.0 / freq).coerceIn(pMin, pMax)
            if (period > baselineDays) continue

            binWeightedSum.fill(0.0)
            binWeightSum.fill(0.0)
            binCount.fill(0)
            for (i in times.indices) {
                val phase = (((times[i] - tMin) % period) + period) % period / period
                val b = (phase * phaseBins).toInt().coerceIn(0, phaseBins - 1)
                pointBin[i] = b
                binWeightedSum[b] += weights[i] * fluxes[i]
                binWeightSum[b] += weights[i]
                binCount[b]++
            }

            // Test box widths from 1 to 10 bins (1.25% to 12.5% of orbit)
            for (widthBins in 1..10) {
                for (startBin in 0 until phaseBins) {
                    var wSumIn = 0.0
                    var wIn = 0.0
                    var nIn = 0
                    for (k in 0 until widthBins) {
                        val b = (startBin + k) % phaseBins
                        wSumIn += binWeightedSum[b]
                        wIn += binWeightSum[b]
                        nIn += binCount[b]
                    }
                    val nOut = valid.size - nIn
                    val wOut = totalWeight - wIn
                    if (nIn < 4 || nOut < 4 || wIn <= 0.0 || wOut <= 0.0) continue

                    val meanIn = wSumIn / wIn
                    val meanOut = (totalWeightedFlux - wSumIn) / wOut
                    if (meanOut <= 0.0) continue
                    val rawDrop = meanOut - meanIn
                    if (rawDrop <= 0.0) continue
                    // SYN-206: Relative depth normalized by out-of-transit mean
                    val relDepth = rawDrop / meanOut

                    val depthError = sqrt((1.0 / wIn) + (1.0 / wOut))
                    val snr = rawDrop / depthError
                    if (!snr.isFinite() || !relDepth.isFinite() || relDepth !in 0.0..1.0 || snr <= bestSnr) continue

                    // SYN-207: Verify >= 2 distinct epochs EACH supported by >= 2 genuinely dipped cadences
                    // (rejects two isolated 1-point negative outliers at different epochs!)
                    val endBin = (startBin + widthBins - 1) % phaseBins
                    val wraps = startBin + widthBins > phaseBins
                    val phaseCenter = ((startBin + widthBins / 2.0) / phaseBins.toDouble()) % 1.0
                    val epochOrigin = tMin + phaseCenter * period

                    var maxPointDrop = 0.0
                    for (i in times.indices) {
                        val b = pointBin[i]
                        val inBox = if (!wraps) b in startBin..endBin else (b >= startBin || b <= endBin)
                        if (inBox) {
                            val drop = (meanOut - fluxes[i]).coerceAtLeast(0.0)
                            if (drop > maxPointDrop) maxPointDrop = drop
                        }
                    }

                    epochCadenceCounts.clear()
                    for (i in times.indices) {
                        val b = pointBin[i]
                        val inBox = if (!wraps) b in startBin..endBin else (b >= startBin || b <= endBin)
                        if (inBox) {
                            val pointDipThreshold = maxOf(2.0 * sigmas[i], 0.25 * maxPointDrop)
                            if (pointDipThreshold > 0.0 && (meanOut - fluxes[i]) >= pointDipThreshold) {
                                val cycleIdx = ((times[i] - epochOrigin) / period).roundToInt()
                                epochCadenceCounts[cycleIdx] = (epochCadenceCounts[cycleIdx] ?: 0) + 1
                            }
                        }
                    }

                    val supportedEpochs = epochCadenceCounts.values.count { it >= 2 }
                    if (supportedEpochs < 2) continue

                    bestSnr = snr
                    bestRelDepth = relDepth
                    bestMeanOut = meanOut
                    bestPeriod = period
                    bestDurHours = (widthBins.toDouble() / phaseBins.toDouble()) * period * 24.0
                    bestPhaseCenter = phaseCenter
                    bestHalfWidthPhase = (widthBins / 2.0) / phaseBins.toDouble()
                    bestEpoch = epochOrigin
                    bestDistinctEpochs = supportedEpochs
                }
            }
        }

        val hasValidPeriodicSignal = bestSnr >= 7.1 &&
            bestRelDepth > 0.0 &&
            bestPeriod in pMin..pMax &&
            bestDistinctEpochs >= 2

        if (hasValidPeriodicSignal) {
            var chi2 = 0.0
            for (i in times.indices) {
                val phase = (((times[i] - tMin) % bestPeriod) + bestPeriod) % bestPeriod / bestPeriod
                var dPhase = abs(phase - bestPhaseCenter)
                if (dPhase > 0.5) dPhase = 1.0 - dPhase
                val model = if (dPhase <= bestHalfWidthPhase) bestMeanOut * (1.0 - bestRelDepth) else bestMeanOut
                val r = (fluxes[i] - model) / sigmas[i]
                chi2 += r * r
            }
            val dof = valid.size - 4
            val chi2Nu = if (dof > 0) chi2 / dof else Double.NaN
            // SYN-208: Report epoch in input time coordinate without falsely labeling it BJD_TDB when scale unverified
            val epochOut = if (bestEpoch.isFinite() && bestEpoch > 0.0) bestEpoch else 0.0
            return PeriodicTransitDetectionResult(
                detectedPeriodDays = bestPeriod,
                detectedPeriodDaysNullable = bestPeriod,
                transitDepthPpm = bestRelDepth * 1e6,
                transitDurationHours = bestDurHours,
                signalToNoiseRatio = bestSnr,
                // SYN-209: Periodic BLS detection is a CANDIDATE, never astrophysically confirmed
                isTransitConfirmed = false,
                isSingleEventDetected = false,
                isPeriodicCandidate = true,
                distinctTransitEpochsCount = bestDistinctEpochs,
                detectionClass = TransitDetectionClass.PERIODIC_CANDIDATE,
                bestFitEpochBjd = epochOut,
                bestFitEpochBjdNullable = epochOut.takeIf { it > 0.0 },
                chiSquaredNu = chi2Nu,
                chiSquaredNuNullable = chi2Nu.takeIf { it.isFinite() },
                phaseFoldedPointsCount = valid.size,
                timeScaleNote = resolvedScaleNote,
                noiseModelNote = noiseNote,
                isAstrophysicallyConfirmed = false
            )
        }

        return buildSingleEventOrNoneResult(fluxes, sigmas, times, valid.size, resolvedScaleNote, noiseNote)
    }

    private data class SingleDipCandidate(
        val snr: Double,
        val relativeDepth: Double,
        val meanOut: Double,
        val centerIdx: Int,
        val width: Int,
        val epoch: Double,
        val durationHours: Double,
        val segmentStart: Int,
        val segmentEndExclusive: Int
    )

    private fun detectSingleBoxDip(
        fluxes: List<Double>,
        sigmas: List<Double>,
        times: List<Double>?
    ): SingleDipCandidate? {
        var best: SingleDipCandidate? = null
        val n = fluxes.size
        // At least three measured samples on each side permit a local dip contrast.
        // Brighter flanks are not proof that either lies outside a physical transit.
        val minBaseline = 3
        val weighted = DoubleArray(n + 1)
        val weights = DoubleArray(n + 1)
        for (i in 0 until n) {
            val w = 1.0 / (sigmas[i] * sigmas[i])
            weights[i + 1] = weights[i] + w
            weighted[i + 1] = weighted[i] + w * fluxes[i]
        }

        // A gap is relative to observed cadence, not a universal six-hour
        // bridge; never use disconnected data as either transit or baseline.
        val maxAllowedStepDays: Double? = if (times != null && times.size >= 3) {
            val diffs = (1 until times.size).map { times[it] - times[it - 1] }
                .filter { it > 0.0 }.sorted()
            diffs.takeIf { it.isNotEmpty() }?.let { 10.0 * it[it.size / 2] }
        } else null
        val boundaries = mutableListOf(0)
        if (times != null && maxAllowedStepDays != null) {
            for (i in 1 until n) {
                if (times[i] - times[i - 1] > maxAllowedStepDays) boundaries.add(i)
            }
        }
        boundaries.add(n)

        for (segment in 0 until boundaries.lastIndex) {
            val first = boundaries[segment]
            val last = boundaries[segment + 1] // exclusive
            if (last - first < 2 * minBaseline + 3) continue
            val totalWeight = weights[last] - weights[first]
            val totalWeightedSum = weighted[last] - weighted[first]
            // Search every observed, bracketed width, using O(1) sufficient
            // statistics per window; no sample-fraction or cadence-count cap.
            for (start in first + minBaseline..last - minBaseline - 3) {
                val wPre = weights[start] - weights[first]
                val sPre = weighted[start] - weighted[first]
                if (wPre <= 0.0) continue
                var minFlux = minOf(fluxes[start], fluxes[start + 1])
                for (end in start + 3..last - minBaseline) {
                    minFlux = minOf(minFlux, fluxes[end - 1])
                    val wIn = weights[end] - weights[start]
                    val wPost = weights[last] - weights[end]
                    val wOut = totalWeight - wIn
                    if (wIn <= 0.0 || wPost <= 0.0 || wOut <= 0.0) continue
                    val wSumIn = weighted[end] - weighted[start]
                    val meanIn = wSumIn / wIn
                    val meanOut = (totalWeightedSum - wSumIn) / wOut
                    if (meanOut <= 0.0) continue
                    val rawDrop = meanOut - meanIn
                    if (rawDrop <= 0.0) continue
                    val relDepth = rawDrop / meanOut
                    val snr = rawDrop / sqrt(1.0 / wIn + 1.0 / wOut)
                    if (!snr.isFinite() || !relDepth.isFinite() || relDepth !in 0.0..1.0 ||
                        (best != null && snr <= best.snr)) continue
                    // Both observed flanks must be brighter on average than
                    // the fitted dip. This is an identifiability condition,
                    // not an additional significance threshold.
                    val meanPre = sPre / wPre
                    val meanPost = (weighted[last] - weighted[end]) / wPost
                    val roundingTolerance = 16.0 * (last - first) * Math.ulp(maxOf(abs(meanIn), abs(meanPre), abs(meanPost)))
                    if (meanPre - meanIn <= roundingTolerance || meanPost - meanIn <= roundingTolerance) continue
                    val maxPointDrop = (meanOut - minFlux).coerceAtLeast(0.0)
                    var dippedCount = 0
                    for (k in start until end) {
                        val dipThreshold = maxOf(2.0 * sigmas[k], 0.25 * maxPointDrop)
                        if (dipThreshold > 0.0 && meanOut - fluxes[k] >= dipThreshold) {
                            dippedCount++
                            if (dippedCount >= 2) break
                        }
                    }
                    if (dippedCount < 2) continue

                    val width = end - start
                    val centerIdx = start + width / 2
                    val epoch = times?.let { (it[start] + it[end - 1]) / 2.0 } ?: 0.0
                    val durHours = times?.let { (it[end - 1] - it[start]) * 24.0 } ?: 0.0
                    best = SingleDipCandidate(snr, relDepth, meanOut, centerIdx, width,
                        epoch, durHours, first, last)
                }
            }
        }
        return best
    }

    private fun buildSingleEventOrNoneResult(
        fluxes: List<Double>,
        sigmas: List<Double>,
        times: List<Double>,
        nPoints: Int,
        timeScaleNote: String,
        noiseModelNote: String
    ): PeriodicTransitDetectionResult {
        val singleDip = detectSingleBoxDip(fluxes, sigmas, times)
        if (singleDip != null && singleDip.snr >= 7.1 && singleDip.relativeDepth > 0.0) {
            val chi2Nu = computeBoxChiSquaredNu(fluxes.subList(singleDip.segmentStart, singleDip.segmentEndExclusive),
                sigmas.subList(singleDip.segmentStart, singleDip.segmentEndExclusive),
                singleDip.centerIdx - singleDip.segmentStart, singleDip.width, singleDip.relativeDepth, singleDip.meanOut)
            val epochOut = if (singleDip.epoch.isFinite() && singleDip.epoch > 0.0) singleDip.epoch else 0.0
            return PeriodicTransitDetectionResult(
                detectedPeriodDays = 0.0,
                detectedPeriodDaysNullable = null,
                transitDepthPpm = singleDip.relativeDepth * 1e6,
                transitDurationHours = singleDip.durationHours,
                signalToNoiseRatio = singleDip.snr,
                isTransitConfirmed = false,
                isSingleEventDetected = true,
                isPeriodicCandidate = false,
                distinctTransitEpochsCount = 1,
                detectionClass = TransitDetectionClass.SINGLE_EVENT_DIP,
                bestFitEpochBjd = epochOut,
                bestFitEpochBjdNullable = epochOut.takeIf { it > 0.0 },
                chiSquaredNu = chi2Nu,
                chiSquaredNuNullable = chi2Nu.takeIf { it.isFinite() },
                phaseFoldedPointsCount = nPoints,
                timeScaleNote = timeScaleNote,
                singleEventCoverage = "BRACKETED_SEARCH",
                noiseModelNote = noiseModelNote,
                isAstrophysicallyConfirmed = false
            )
        }

        // SYN-211: Flat baseline model fits only 1 parameter (mean/median level), NOT 4
        val flatChi2 = computeFlatChiSquaredNu(fluxes, sigmas, fittedParams = 1)
        return PeriodicTransitDetectionResult(
            detectedPeriodDays = 0.0,
            detectedPeriodDaysNullable = null,
            transitDepthPpm = 0.0,
            transitDurationHours = 0.0,
            signalToNoiseRatio = 0.0,
            isTransitConfirmed = false,
            isSingleEventDetected = false,
            isPeriodicCandidate = false,
            distinctTransitEpochsCount = 0,
            detectionClass = TransitDetectionClass.NONE,
            bestFitEpochBjd = 0.0,
            bestFitEpochBjdNullable = null,
            chiSquaredNu = flatChi2,
            chiSquaredNuNullable = flatChi2.takeIf { it.isFinite() },
            phaseFoldedPointsCount = nPoints,
            timeScaleNote = timeScaleNote,
                singleEventCoverage = if (singleDip == null) "NO_BRACKETED_WINDOW" else "BRACKETED_SEARCH",
            noiseModelNote = noiseModelNote,
            isAstrophysicallyConfirmed = false
        )
    }

    private fun computeFlatChiSquaredNu(fluxes: List<Double>, sigmas: List<Double>, fittedParams: Int): Double {
        val dof = fluxes.size - fittedParams
        if (dof <= 0) return Double.NaN
        var chi2 = 0.0
        for (i in fluxes.indices) {
            val r = (fluxes[i] - 1.0) / sigmas[i]
            chi2 += r * r
        }
        return chi2 / dof
    }

    private fun computeBoxChiSquaredNu(
        fluxes: List<Double>,
        sigmas: List<Double>,
        centerIdx: Int,
        width: Int,
        depth: Double,
        meanOut: Double
    ): Double {
        val dof = fluxes.size - 4 // center, width, depth, baseline
        if (dof <= 0) return Double.NaN
        val start = centerIdx - width / 2
        val end = start + width - 1
        var chi2 = 0.0
        for (i in fluxes.indices) {
            val model = if (i in start..end) meanOut * (1.0 - depth) else meanOut
            val r = (fluxes[i] - model) / sigmas[i]
            chi2 += r * r
        }
        return chi2 / dof
    }

    private fun emptyResult(nPoints: Int, noiseNote: String = "INSUFFICIENT_DATA"): PeriodicTransitDetectionResult {
        // SYN-212: Return NaN / null chiSquaredNu when insufficient data instead of misleading 0.0
        return PeriodicTransitDetectionResult(
            detectedPeriodDays = 0.0,
            detectedPeriodDaysNullable = null,
            transitDepthPpm = 0.0,
            transitDurationHours = 0.0,
            signalToNoiseRatio = 0.0,
            isTransitConfirmed = false,
            isSingleEventDetected = false,
            isPeriodicCandidate = false,
            distinctTransitEpochsCount = 0,
            detectionClass = TransitDetectionClass.NONE,
            bestFitEpochBjd = 0.0,
            bestFitEpochBjdNullable = null,
            chiSquaredNu = Double.NaN,
            chiSquaredNuNullable = null,
            phaseFoldedPointsCount = nPoints,
            timeScaleNote = "INSUFFICIENT_DATA",
            singleEventCoverage = "UNAVAILABLE",
            noiseModelNote = noiseNote,
            isAstrophysicallyConfirmed = false
        )
    }
}
