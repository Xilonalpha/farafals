package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.*
import com.synthesis.domain.model.xilon.*
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Real Photometric Dip Scanner Utility.
 * Scans actual phase-folded or time-series light curve samples for statistically significant
 * flux depressions above an exploratory MAD noise floor (not calibrated significance), without dummy fallback injections.
 */
@Singleton
class TransitDipScannerUtility @Inject constructor() {

    private data class NormalizedPoint(val x: Double, val flux: Double)

    fun scanTransitDips(detection: XilonDetectionResult, thresholdSigma: Double): TransitDipScanReport =
        scanDvResiduals(detection, thresholdSigma)

    // MAST DV LC_DETREND/LC_INIT are fractional residuals around zero.
    // Convert before the positive relative-flux scanner; never discard negative residuals.
    fun scanDvResiduals(
        detection: XilonDetectionResult,
        thresholdSigma: Double,
        checkActive: () -> Unit = {}
    ): TransitDipScanReport {
        val series = detection.foldedPhotometry
        val points = series?.points.orEmpty().mapIndexed { i, point ->
            if ((i and 1023) == 0) checkActive()
            NormalizedPoint(point.phase, 1.0 + point.detrendedFlux)
        }
        return scanNormalizedPoints(detection.star.ticId, points, series?.periodDays ?: 0.0,
            detection.transitDurationHours, thresholdSigma, true,
            phaseUnit = series?.phaseUnit ?: PhaseUnit.UNKNOWN,
            checkActive = checkActive).copy(provenance = series?.provenance)
    }

    fun scanForRecurringDips(
        ticId: String,
        points: List<Any>,
        nominalPeriodDays: Double,
        expectedDurationHours: Double,
        sigmaThreshold: Double
    ): TransitDipScanReport {
        val extracted = mutableListOf<NormalizedPoint>()
        var isPhaseDomain = true

        for (pt in points) {
            when (pt) {
                is MastPhotometryPoint -> {
                    if (!pt.displayOnly && !pt.isBinnedVisualAggregate && pt.detrendedFlux.isFinite() && pt.phase.isFinite()) {
                        extracted.add(NormalizedPoint(pt.phase, 1.0 + pt.detrendedFlux))
                    }
                }
                is PhotometricDataPoint -> {
                    isPhaseDomain = false
                    if (pt.relativeFlux.isFinite() && pt.bjdTime.isFinite()) {
                        extracted.add(NormalizedPoint(pt.bjdTime, pt.relativeFlux))
                    }
                }
                is FramePhotometrySample -> {
                    isPhaseDomain = false
                    if (pt.normalizedFlux.isFinite() && pt.bjd.isFinite()) {
                        extracted.add(NormalizedPoint(pt.bjd, pt.normalizedFlux))
                    }
                }
                is Pair<*, *> -> {
                    val x = (pt.first as? Number)?.toDouble()
                    val y = (pt.second as? Number)?.toDouble()
                    if (x != null && y != null && x.isFinite() && y.isFinite()) {
                        extracted.add(NormalizedPoint(x, y))
                    }
                }
            }
        }

        return scanNormalizedPoints(
            ticId = ticId,
            points = extracted,
            nominalPeriodDays = nominalPeriodDays,
            expectedDurationHours = expectedDurationHours,
            sigmaThreshold = sigmaThreshold,
            isPhaseDomain = isPhaseDomain
        )
    }

    private fun scanNormalizedPoints(
        ticId: String,
        points: List<NormalizedPoint>,
        nominalPeriodDays: Double,
        expectedDurationHours: Double,
        sigmaThreshold: Double,
        isPhaseDomain: Boolean,
        phaseUnit: PhaseUnit = PhaseUnit.ORBITAL_PHASE,
        checkActive: () -> Unit = {}
    ): TransitDipScanReport {
        val finite = points.filter { it.x.isFinite() && it.flux.isFinite() && it.flux > 0.0 }
        // Two separate chronological cadences can have exactly the same folded phase.
        // Deduplication by phase would silently remove both measurements.
        val valid = if (isPhaseDomain) finite else finite.groupBy { it.x }.values.mapNotNull { it.singleOrNull() }
        val reportedUnit = phaseUnit.takeIf { isPhaseDomain && it != PhaseUnit.UNKNOWN }
        checkActive()
        if (valid.size < 8 || !sigmaThreshold.isFinite() || sigmaThreshold < 2.0) {
            return TransitDipScanReport(
                ticId = ticId,
                totalDipsFound = 0,
                primaryDip = null,
                secondaryDip = null,
                allDips = emptyList(),
                recurrenceVerdict = DipRecurrenceVerdict.IRREGULAR_NOISE_OR_STELLAR_VARIATION,
                recurrencePeriodCandidateDays = null,
                oddEvenDepthRatio = null,
                oddEvenConsistencySigma = null,
                noiseFloorPpm = Double.NaN,
                detectionThresholdSigma = sigmaThreshold,
                scientificDiagnosis = "Date fotometrice insuficiente (${points.size} puncte) pentru scanarea scăderilor de tranzit.",
                overallConfidenceScore = 0.0,
                analyzedCadences = valid.size,
                foldedPhaseUnit = reportedUnit
            )
        }

        val sorted = valid.sortedBy { it.x }
        val fluxes = sorted.map { it.flux }
        val sortedFluxes = fluxes.sorted()
        val baseline = sortedFluxes[sortedFluxes.size / 2].takeIf { it > 0.0 } ?: 1.0
        val normPoints = sorted.map { NormalizedPoint(it.x, it.flux / baseline) }

        // Descriptive all-curve scale via MAD; includes the in-transit points.
        val absDevs = normPoints.map { abs(it.flux - 1.0) }.sorted()
        val sigmaPoint = 1.4826 * absDevs[absDevs.size / 2]
        if (!sigmaPoint.isFinite() || sigmaPoint <= 0.0) return TransitDipScanReport(
            ticId, 0, null, null, emptyList(), DipRecurrenceVerdict.IRREGULAR_NOISE_OR_STELLAR_VARIATION,
            null, null, null, Double.NaN, sigmaThreshold, "Zgomot MAD neestimabil; detecția nu a fost evaluată.",
            analyzedCadences = valid.size, foldedPhaseUnit = reportedUnit
        )
        val noiseFloorPpm = sigmaPoint * 1e6

        // Identify contiguous flux depressions below 1 - 1.5*sigmaPoint
        val dipSegments = mutableListOf<List<NormalizedPoint>>()
        val current = mutableListOf<NormalizedPoint>()
        val perPointTrigger = 1.0 - 1.5 * sigmaPoint
        val gaps = normPoints.zipWithNext { a, b -> b.x - a.x }.filter { it > 0.0 }.sorted()
        val maxGap = 3.0 * (gaps.getOrNull(gaps.size / 2) ?: 0.0)

        for ((index, pt) in normPoints.withIndex()) {
            if ((index and 1023) == 0) checkActive()
            if (current.isNotEmpty() && pt.x - current.last().x > maxGap) {
                if (current.size >= 2) dipSegments.add(current.toList())
                current.clear()
            }
            if (pt.flux < perPointTrigger) {
                current.add(pt)
            } else {
                if (current.size >= 2) {
                    dipSegments.add(current.toList())
                }
                current.clear()
            }
        }
        if (current.size >= 2) dipSegments.add(current.toList())

        val detectedDips = mutableListOf<DetectedDipSignal>()
        val periodHours = if (nominalPeriodDays > 0.0) nominalPeriodDays * 24.0 else 0.0

        for ((index, seg) in dipSegments.withIndex()) {
            if ((index and 127) == 0) checkActive()
            val meanFlux = seg.map { it.flux }.average()
            val depthFrac = (1.0 - meanFlux).coerceAtLeast(0.0)
            val nIn = seg.size.toDouble()
            val nOut = (normPoints.size - seg.size).coerceAtLeast(1).toDouble()
            val snr = depthFrac / (sigmaPoint * sqrt(1.0 / nIn + 1.0 / nOut))
            if (snr < sigmaThreshold.coerceAtLeast(2.0)) continue

            val startX = seg.first().x
            val endX = seg.last().x
            val centerX = (startX + endX) / 2.0
            val spanX = endX - startX

            // U-shape vs V-shape morphology score: compare central 40% depth vs full segment depth
            val innerStart = (seg.size * 0.3).toInt()
            val innerEnd = (seg.size * 0.7).toInt().coerceAtLeast(innerStart + 1)
            val innerDepth = (1.0 - seg.subList(innerStart, innerEnd).map { it.flux }.average()).coerceAtLeast(1e-9)
            val peakDepth = (1.0 - (seg.minOfOrNull { it.flux } ?: 1.0)).coerceAtLeast(1e-9)
            // Flat-bottomed U-transit has innerDepth ~ peakDepth (ratio -> 1.0); sharp V has mean/peak ~ 0.5
            val flatness = (depthFrac / peakDepth).coerceIn(0.0, 1.0)
            val shapeScore = ((flatness - 0.45) / 0.45).coerceIn(0.0, 1.0)

            val shapeClass = when {
                snr < 5.0 -> DipShapeClassification.SHALLOW_SUB_THRESHOLD
                shapeScore >= 0.45 -> DipShapeClassification.U_SHAPED_TRANSIT
                else -> DipShapeClassification.V_SHAPED_BINARY
            }

            val depthPpm = depthFrac * 1e6
            val magDelta = -2.5 * log10(meanFlux)
            val hoursPerUnit = when {
                !isPhaseDomain -> 24.0
                phaseUnit == PhaseUnit.HOURS_FROM_MID_TRANSIT -> 1.0
                periodHours > 0.0 && phaseUnit == PhaseUnit.ORBITAL_PHASE -> periodHours
                else -> Double.NaN
            }
            val durationHours = spanX * hoursPerUnit
            val centerTimeHours = if (isPhaseDomain) centerX * hoursPerUnit else (centerX - sorted.first().x) * 24.0
            // Heuristic SNR-derived ranking score (NOT a calibrated statistical probability)
            val snrRankingScore = (100.0 * (1.0 - exp(-snr / 8.0))).coerceIn(0.0, 99.5)

            detectedDips.add(
                DetectedDipSignal(
                    dipIndex = detectedDips.size + 1,
                    label = "",
                    centerPhase = centerX,
                    centerTimeHours = centerTimeHours,
                    ingressPhase = startX,
                    egressPhase = endX,
                    durationHours = durationHours,
                    depthPpm = depthPpm,
                    depthMagnitudeDelta = magDelta,
                    snrSigma = snr,
                    shapeScore = shapeScore,
                    shapeClassification = shapeClass,
                    inTransitPointsCount = seg.size,
                    isPeriodicMatch = false, // Evaluated below only when >=2 distinct epochs match periodicity
                    isPrimaryTransit = false,
                    phaseRangeStart = startX - spanX * 0.5,
                    phaseRangeEnd = endX + spanX * 0.5,
                    confidenceScore = snrRankingScore
                )
            )
        }

        // Verify genuine multi-epoch periodicity: a single dip (even with high SNR) NEVER proves periodicity
        val periodicCenters: Set<Double> = if (!isPhaseDomain && detectedDips.size >= 2 && nominalPeriodDays.isFinite() && nominalPeriodDays > 0.0) {
            val toleranceDays = (expectedDurationHours / 24.0).coerceAtLeast(0.02 * nominalPeriodDays)
            detectedDips.filter { dip ->
                detectedDips.any { other ->
                    other !== dip && run {
                        val dt = abs(other.centerPhase - dip.centerPhase)
                        val cycles = (dt / nominalPeriodDays).roundToInt()
                        cycles >= 1 && abs(dt - cycles * nominalPeriodDays) <= toleranceDays
                    }
                }
            }.map { it.centerPhase }.toSet()
        } else {
            emptySet()
        }

        val ranked = detectedDips.sortedByDescending { it.snrSigma }.mapIndexed { idx, dip ->
            val isPrimary = idx == 0
            dip.copy(
                dipIndex = idx + 1,
                label = if (isPrimary) "Scăderea cu scorul maxim" else "Scădere #${idx + 1}",
                isPrimaryTransit = isPrimary,
                isPeriodicMatch = dip.centerPhase in periodicCenters && dip.snrSigma >= 7.1
            )
        }

        val primary = ranked.firstOrNull()
        val secondary = ranked.getOrNull(1)

        // Odd/Even depth test is only statistically valid on chronologically ordered time-series transits
        // (sorting by SNR descending would artificially bias oddDepth > evenDepth; phase-folded curves already combine all epochs).
        val oddEvenRatio: Double?
        val oddEvenSigma: Double?
        if (!isPhaseDomain && ranked.size >= 2) {
            val chronological = ranked.sortedBy { it.centerPhase }
            val oddDips = chronological.filterIndexed { i, _ -> i % 2 == 0 }
            val evenDips = chronological.filterIndexed { i, _ -> i % 2 == 1 }
            val oddDepth = oddDips.map { it.depthPpm }.average()
            val evenDepth = evenDips.map { it.depthPpm }.average()
            oddEvenRatio = if (evenDepth > 0.0) oddDepth / evenDepth else null

            // Uncertainty on group mean: sigma_mean = sqrt(sum(sigma_i^2)) / N
            val oddMeanVar = oddDips.sumOf { d ->
                val s = d.depthPpm / d.snrSigma.coerceAtLeast(1e-3)
                s * s
            } / (oddDips.size * oddDips.size).coerceAtLeast(1)
            val evenMeanVar = evenDips.sumOf { d ->
                val s = d.depthPpm / d.snrSigma.coerceAtLeast(1e-3)
                s * s
            } / (evenDips.size * evenDips.size).coerceAtLeast(1)
            val combinedSe = sqrt(oddMeanVar + evenMeanVar).coerceAtLeast(1e-3)
            oddEvenSigma = abs(oddDepth - evenDepth) / combinedSe
        } else {
            oddEvenRatio = null
            oddEvenSigma = null
        }

        val verdict = when {
            primary == null -> DipRecurrenceVerdict.IRREGULAR_NOISE_OR_STELLAR_VARIATION
            secondary != null && reportedUnit != null &&
                (reportedUnit == PhaseUnit.ORBITAL_PHASE || periodHours > 0.0) &&
                abs(abs(secondary.centerPhase - primary.centerPhase) /
                    (if (reportedUnit == PhaseUnit.ORBITAL_PHASE) 1.0 else periodHours) - 0.5) < 0.1 ->
                DipRecurrenceVerdict.PRIMARY_AND_SECONDARY_OCCULTATION
            !isPhaseDomain && ranked.count { it.isPeriodicMatch } >= 2 && oddEvenSigma != null && oddEvenSigma < 3.0 ->
                DipRecurrenceVerdict.PERIODIC_TRANSIT_SERIES
            !isPhaseDomain && ranked.size == 1 && primary.snrSigma >= 7.1 ->
                DipRecurrenceVerdict.MONO_TRANSIT_ISOLATED
            else ->
                DipRecurrenceVerdict.IRREGULAR_NOISE_OR_STELLAR_VARIATION
        }

        val overallConfidence = primary?.confidenceScore ?: 0.0
        val diagnosis = when {
            primary == null ->
                "Nicio scădere fotometrică nu depășește pragul de ${String.format(Locale.US, "%.1f", sigmaThreshold)} " +
                    "(zgomot MAD măsurat: ${noiseFloorPpm.toInt()} ppm pe ${normPoints.size} puncte)."
            else ->
                "Detectate ${ranked.size} scăderi fotometrice reale: semnal principal ΔF = ${primary.depthPpm.toInt()} ppm " +
                    "(SNR = ${String.format(Locale.US, "%.1f", primary.snrSigma)}, formă ${primary.shapeClassification.label}, " +
                    "zgomot MAD = ${noiseFloorPpm.toInt()} ppm)."
        }

        return TransitDipScanReport(
            ticId = ticId,
            totalDipsFound = ranked.size,
            primaryDip = primary,
            secondaryDip = secondary,
            allDips = ranked,
            recurrenceVerdict = verdict,
            recurrencePeriodCandidateDays = if (verdict == DipRecurrenceVerdict.PERIODIC_TRANSIT_SERIES) nominalPeriodDays else null,
            oddEvenDepthRatio = oddEvenRatio,
            oddEvenConsistencySigma = oddEvenSigma,
            noiseFloorPpm = noiseFloorPpm,
            detectionThresholdSigma = sigmaThreshold,
            scientificDiagnosis = diagnosis,
            overallConfidenceScore = overallConfidence,
            analyzedCadences = valid.size,
            foldedPhaseUnit = reportedUnit
        )
    }
}
