package com.synthesis.service

import com.synthesis.domain.model.exoplanet.DetectedStar
import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.domain.model.exoplanet.PeriodicTransitDetectionResult
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Astronomical Computer Vision & Aperture Photometry Engine.
 * Implements real sub-pixel star centroiding (intensity 1st moments),
 * FWHM seeing measurement (intensity 2nd moments), circular aperture integration
 * with annular sky background subtraction, frame-to-frame star tracking,
 * differential light curve extraction, and periodic transit parameter inversion (BLS).
 */
@Singleton
class TelescopeVisionPhotometryEngine @Inject constructor(
    private val periodicEngine: PeriodicTransitAnalysisEngine
) {

    /**
     * Analyzes a 2D float luminance buffer (e.g. from Camera2 or raw FITS),
     * discovers stellar point sources, and computes centroids with sub-pixel precision.
     */
    fun detectStars(
        pixels: FloatArray,
        width: Int,
        height: Int,
        sigmaThreshold: Float = 3.5f,
        maxStars: Int = 30,
        gainElectronsPerAdu: Double? = null,
        readNoiseElectrons: Double = Double.NaN,
        saturationLimitAdu: Float? = null
    ): List<DetectedStar> {
        if (width <= 0 || height <= 0 || pixels.size.toLong() < width.toLong() * height.toLong()) return emptyList()

        // 1. Estimate background median & robust dispersion using unit-agnostic scaling (works for both ADU and normalized 0..1 images)
        val sampleStep = if (width * height > 65_536) 8 else 2
        val sampleList = ArrayList<Float>((width / sampleStep + 1) * (height / sampleStep + 1))
        for (y in 0 until height step sampleStep) {
            for (x in 0 until width step sampleStep) {
                val v = pixels[y * width + x]
                if (v.isFinite()) sampleList.add(v)
            }
        }
        if (sampleList.isEmpty()) return emptyList()
        sampleList.sort()
        val sampleCount = sampleList.size
        val bgMedian = sampleList[sampleCount / 2]
        val q25 = sampleList[(sampleCount / 4).coerceIn(0, sampleCount - 1)]
        val q75 = sampleList[((sampleCount * 3) / 4).coerceIn(0, sampleCount - 1)]
        val iqrSigma = (q75 - q25) / 1.349f
        val dynamicRange = (sampleList[sampleCount - 1] - sampleList[0]).coerceAtLeast(0f)
        // Relative noise floor: prevents flat zero-noise images from dividing by 0 while preserving sensitivity on [0, 1] normalized frames
        val minNoiseFloor = maxOf(dynamicRange * 1e-4f, abs(bgMedian) * 1e-6f, 1e-9f)
        val bgSigma = maxOf(iqrSigma, minNoiseFloor)
        val detectionThreshold = bgMedian + (sigmaThreshold * bgSigma)

        // 2. Scan EVERY pixel (searchStep = 1) so 1-pixel PSF shifts are detected identically
        val candidateStars = mutableListOf<DetectedStar>()
        val margin = minOf(16, (minOf(width, height) / 4).coerceAtLeast(2))

        for (y in margin until height - margin) {
            for (x in margin until width - margin) {
                val idx = y * width + x
                val centerVal = pixels[idx]
                if (!centerVal.isFinite() || centerVal <= detectionThreshold) continue
                // Local 3x3 maximum (strictly >= all neighbors, strictly > at least one; deterministic tie-break on earlier pixels)
                var isPeak = true
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val neighbor = pixels[(y + dy) * width + (x + dx)]
                        val isEarlier = dy < 0 || (dy == 0 && dx < 0)
                        if (neighbor > centerVal || (isEarlier && neighbor >= centerVal)) {
                            isPeak = false
                            break
                        }
                    }
                    if (!isPeak) break
                }

                if (isPeak) {
                    val star = computeStarDetails(
                        id = candidateStars.size + 1,
                        peakX = x,
                        peakY = y,
                        pixels = pixels,
                        width = width,
                        height = height,
                        bgMedian = bgMedian,
                        bgSigma = bgSigma,
                        gainElectronsPerAdu = gainElectronsPerAdu,
                        readNoiseElectrons = readNoiseElectrons,
                        saturationLimitAdu = saturationLimitAdu
                    )
                    if (star != null) {
                        val alreadyFound = candidateStars.any {
                            hypot(it.x - star.x, it.y - star.y) < 8.0f
                        }
                        if (!alreadyFound) {
                            candidateStars.add(star)
                        }
                    }
                }
            }
        }

        return candidateStars.sortedByDescending { it.netFlux }.take(maxStars)
    }

    /**
     * Computes the 1st intensity moments for sub-pixel centroid:
     * X_c = sum(x * (I - bg)) / sum(I - bg)
     * and 2nd moments for FWHM seeing:
     * sigma_r^2 = sum(r^2 * (I - bg)) / sum(I - bg), FWHM = 2.35482 * sigma_1D (unclamped, with quality flag).
     */
    fun computeStarDetails(
        id: Int,
        peakX: Int,
        peakY: Int,
        pixels: FloatArray,
        width: Int,
        height: Int,
        bgMedian: Float,
        bgSigma: Float,
        windowRadius: Int = 5,
        apertureRadius: Float = 6.0f,
        skyInRadius: Float = 12.0f,
        skyOutRadius: Float = 20.0f,
        gainElectronsPerAdu: Double? = null,
        readNoiseElectrons: Double = Double.NaN,
        saturationLimitAdu: Float? = null
    ): DetectedStar? {
        if (width <= 0 || height <= 0 || pixels.size.toLong() < width.toLong() * height ||
            peakX !in 0 until width || peakY !in 0 until height || !bgMedian.isFinite() ||
            windowRadius !in 1..minOf(width, height) || !apertureRadius.isFinite() ||
            !skyInRadius.isFinite() || !skyOutRadius.isFinite() || apertureRadius <= 0f ||
            skyInRadius <= apertureRadius || skyOutRadius <= skyInRadius || skyOutRadius > maxOf(width, height)) return null
        var sumI = 0.0
        var sumX = 0.0
        var sumY = 0.0
        var peakAdu = -Float.MAX_VALUE

        val xMin = (peakX - windowRadius).coerceAtLeast(0)
        val xMax = (peakX + windowRadius).coerceAtMost(width - 1)
        val yMin = (peakY - windowRadius).coerceAtLeast(0)
        val yMax = (peakY + windowRadius).coerceAtMost(height - 1)

        for (y in yMin..yMax) {
            for (x in xMin..xMax) {
                val valPix = pixels[y * width + x]
                if (!valPix.isFinite()) continue
                if (valPix > peakAdu) peakAdu = valPix
                val weight = (valPix - bgMedian).coerceAtLeast(0f).toDouble()
                sumI += weight
                sumX += x * weight
                sumY += y * weight
            }
        }

        if (sumI <= 1e-12 || !peakAdu.isFinite()) return null

        val subX = (sumX / sumI).toFloat()
        val subY = (sumY / sumI).toFloat()

        // 2nd moment for FWHM (unclamped raw estimate + quality flag — SYN-450)
        var sumR2 = 0.0
        for (y in yMin..yMax) {
            for (x in xMin..xMax) {
                val valPix = pixels[y * width + x]
                if (!valPix.isFinite()) continue
                val weight = (valPix - bgMedian).coerceAtLeast(0f).toDouble()
                val dx = x - subX
                val dy = y - subY
                sumR2 += (dx * dx + dy * dy) * weight
            }
        }
        val sigma1D = sqrt((sumR2 / (2.0 * sumI)).coerceAtLeast(0.0))
        val fwhm = (2.35482 * sigma1D).toFloat()
        val fwhmQuality = when {
            fwhm < 1.0f -> "UNDERSAMPLED"
            fwhm > 15.0f -> "EXTENDED_OR_DEFOCUSED"
            else -> "OK"
        }

        if (!subX.isFinite() || !subY.isFinite() || subX - apertureRadius < 0 ||
            subY - apertureRadius < 0 || subX + apertureRadius > width - 1 ||
            subY + apertureRadius > height - 1) return null
        // Pixel-center circular aperture photometry with annular sky subtraction
        val apR2 = apertureRadius * apertureRadius
        val skyInR2 = skyInRadius * skyInRadius
        val skyOutR2 = skyOutRadius * skyOutRadius

        var totalApFlux = 0.0
        var apPixelCount = 0
        val skySamples = mutableListOf<Float>()

        val skyBoxRadius = skyOutRadius.toInt() + 1
        val sxMin = (subX - skyBoxRadius).toInt().coerceAtLeast(0)
        val sxMax = (subX + skyBoxRadius).toInt().coerceAtMost(width - 1)
        val syMin = (subY - skyBoxRadius).toInt().coerceAtLeast(0)
        val syMax = (subY + skyBoxRadius).toInt().coerceAtMost(height - 1)

        for (y in syMin..syMax) {
            for (x in sxMin..sxMax) {
                val dx = x - subX
                val dy = y - subY
                val dist2 = dx * dx + dy * dy
                val pix = pixels[y * width + x]
                if (!pix.isFinite()) {
                    if (dist2 <= apR2) return null
                    continue
                }

                if (dist2 <= apR2) {
                    peakAdu = maxOf(peakAdu, pix)
                    totalApFlux += pix
                    apPixelCount++
                } else if (dist2 in skyInR2..skyOutR2) {
                    skySamples.add(pix)
                }
            }
        }

        if (skySamples.size < 20 || apPixelCount == 0) return null
        skySamples.sort()
        fun median(values: List<Double>): Double = values[values.size / 2] / 2.0 + values[(values.size - 1) / 2] / 2.0
        val skyMedian = median(skySamples.map { it.toDouble() })
        val skySigma = 1.4826 * median(skySamples.map { abs(it.toDouble() - skyMedian) }.sorted())
        val netFlux = totalApFlux - apPixelCount * skyMedian
        if (!netFlux.isFinite() || netFlux <= 0.0) return null
        val nSky = skySamples.size.toDouble()
        val factor = apPixelCount * (1.0 + PI / 2.0 * apPixelCount / nSky)
        val isSnrCalibrated = gainElectronsPerAdu != null && gainElectronsPerAdu.isFinite() && gainElectronsPerAdu > 0.0 && readNoiseElectrons.isFinite() && readNoiseElectrons >= 0.0
        val snr = if (isSnrCalibrated) {
            val g = gainElectronsPerAdu!!
            val signal = netFlux * g
            val skyVariance = maxOf((skySigma * g).pow(2), g * maxOf(skyMedian, 0.0) + readNoiseElectrons.pow(2))
            val variance = signal + factor * skyVariance
            if (variance.isFinite() && variance > 0.0) signal / sqrt(variance) else Double.NaN
        } else {
            val noise = sqrt(factor) * skySigma
            if (noise.isFinite() && noise > 0.0) netFlux / noise else Double.NaN
        }

        // SYN-452: Respect explicit detector saturation limit (e.g. 4095 for 12-bit, 65535 for 16-bit)
        val limitKnown = saturationLimitAdu != null && saturationLimitAdu.isFinite() && saturationLimitAdu > 0f
        val isSaturated = limitKnown && peakAdu >= saturationLimitAdu!!

        return DetectedStar(
            id = id,
            x = subX,
            y = subY,
            peakAdu = peakAdu,
            fwhmPix = fwhm,
            totalFlux = totalApFlux,
            skyFluxPerPix = skyMedian,
            netFlux = netFlux,
            snr = snr,
            isSaturated = isSaturated,
            isLinearityLimitKnown = limitKnown,
            isSnrCalibrated = isSnrCalibrated,
            fwhmQualityFlag = fwhmQuality
        )
    }

    /**
     * Tracks a previously assigned star (target or comparison) across a new frame,
     * searching within a local drift bounding box while rejecting vanished targets and bright neighbor hijacks (SYN-453).
     */
    fun trackStarCentroid(
        previousStar: DetectedStar,
        pixels: FloatArray,
        width: Int,
        height: Int,
        searchRadiusPix: Float = 15.0f,
        apertureRadius: Float = 6.0f,
        skyInRadius: Float = 12.0f,
        skyOutRadius: Float = 20.0f,
        gainElectronsPerAdu: Double? = null,
        readNoiseElectrons: Double = Double.NaN,
        saturationLimitAdu: Float? = null,
        minTrackSnr: Double = 3.0
    ): DetectedStar? {
        if (width <= 0 || height <= 0 || pixels.size.toLong() < width.toLong() * height.toLong()) return null
        val px = previousStar.x.roundToInt()
        val py = previousStar.y.roundToInt()

        // Compute local annular background median and IQR sigma around previous star position first
        val sampleVals = mutableListOf<Float>()
        val bgBox = skyOutRadius.toInt().coerceAtLeast(12)
        val bxMin = (px - bgBox).coerceAtLeast(0)
        val bxMax = (px + bgBox).coerceAtMost(width - 1)
        val byMin = (py - bgBox).coerceAtLeast(0)
        val byMax = (py + bgBox).coerceAtMost(height - 1)
        val apR2 = apertureRadius * apertureRadius
        for (y in byMin..byMax step 2) {
            for (x in bxMin..bxMax step 2) {
                val dx = x - previousStar.x
                val dy = y - previousStar.y
                if (dx * dx + dy * dy > apR2) {
                    val v = pixels[y * width + x]
                    if (v.isFinite()) sampleVals.add(v)
                }
            }
        }
        sampleVals.sort()
        val localBgMedian = if (sampleVals.isNotEmpty()) {
            sampleVals[sampleVals.size / 2]
        } else {
            previousStar.skyFluxPerPix.toFloat()
        }
        val localRange = if (sampleVals.size >= 2) (sampleVals.last() - sampleVals.first()).coerceAtLeast(0f) else 0f
        val localNoiseFloor = maxOf(localRange * 1e-4f, abs(localBgMedian) * 1e-6f, 1e-9f)
        val localBgSigma = if (sampleVals.size >= 4) {
            val q25 = sampleVals[sampleVals.size / 4]
            val q75 = sampleVals[(sampleVals.size * 3) / 4]
            maxOf((q75 - q25) / 1.349f, localNoiseFloor)
        } else {
            localNoiseFloor
        }

        // Find all candidate local peaks inside search radius above detection threshold
        val rInt = searchRadiusPix.toInt()
        val xMin = (px - rInt).coerceAtLeast(1)
        val xMax = (px + rInt).coerceAtMost(width - 2)
        val yMin = (py - rInt).coerceAtLeast(1)
        val yMax = (py + rInt).coerceAtMost(height - 2)
        val peakThreshold = localBgMedian + (minTrackSnr.toFloat() * localBgSigma)

        val candidates = mutableListOf<DetectedStar>()
        for (y in yMin..yMax) {
            for (x in xMin..xMax) {
                val dx = x - previousStar.x
                val dy = y - previousStar.y
                if (dx * dx + dy * dy > searchRadiusPix * searchRadiusPix) continue
                val v = pixels[y * width + x]
                if (!v.isFinite() || v <= peakThreshold) continue
                var isLocalMax = true
                for (oy in -1..1) {
                    for (ox in -1..1) {
                        if (ox == 0 && oy == 0) continue
                        val nb = pixels[(y + oy) * width + (x + ox)]
                        val isEarlier = oy < 0 || (oy == 0 && ox < 0)
                        if (nb > v || (isEarlier && nb >= v)) {
                            isLocalMax = false
                            break
                        }
                    }
                    if (!isLocalMax) break
                }
                if (isLocalMax) {
                    val cand = computeStarDetails(
                        id = previousStar.id,
                        peakX = x,
                        peakY = y,
                        pixels = pixels,
                        width = width,
                        height = height,
                        bgMedian = localBgMedian,
                        bgSigma = localBgSigma,
                        apertureRadius = apertureRadius,
                        skyInRadius = skyInRadius,
                        skyOutRadius = skyOutRadius,
                        gainElectronsPerAdu = gainElectronsPerAdu,
                        readNoiseElectrons = readNoiseElectrons,
                        saturationLimitAdu = saturationLimitAdu
                    )
                    if (cand != null && cand.snr >= minTrackSnr) {
                        candidates.add(cand)
                    }
                }
            }
        }
        if (candidates.isEmpty()) return null

        // Score candidates by proximity + flux consistency with previousStar so a vanished target does not hijack a much brighter distant neighbor
        val matched = candidates
            .filter { cand ->
                if (previousStar.netFlux > 0.0) {
                    val fluxRatio = cand.netFlux / previousStar.netFlux
                    fluxRatio in 0.2..3.5
                } else {
                    true
                }
            }
            .minByOrNull { cand ->
                val distNorm = hypot(cand.x - previousStar.x, cand.y - previousStar.y) / searchRadiusPix.coerceAtLeast(1f)
                val fluxPenalty = if (previousStar.netFlux > 0.0) {
                    abs(ln((cand.netFlux / previousStar.netFlux).coerceAtLeast(1e-6)))
                } else 0.0
                distNorm + 0.5 * fluxPenalty
            } ?: return null

        return matched.copy(
            isTarget = previousStar.isTarget,
            isComparison = previousStar.isComparison,
            trackingStatus = "TRACKED"
        )
    }

    /**
     * Executes real-time differential photometry:
     * Relative Flux = Target Flux / Ensemble Comparison Stars Flux.
     * SYN-454: Separates differential mode from raw-flux mode (never mixes raw flux with a differential baseline when all comparison stars drop out).
     * SYN-455: Emits NaN fluxError when target SNR <= 0 or invalid (never 0.0).
     * SYN-456: Filters saturated/invalid comparison stars out of the ensemble.
     */
    fun processFramePhotometry(
        frameIndex: Long,
        timestampMs: Long,
        timeMinutes: Double,
        bjd: Double,
        targetStar: DetectedStar,
        comparisonStars: List<DetectedStar>,
        referenceBaselineRatio: Double,
        initialTargetX: Float,
        initialTargetY: Float,
        requireDifferentialMode: Boolean = comparisonStars.isNotEmpty()
    ): FramePhotometrySample {
        val targetFlux = targetStar.netFlux
        val saturatedCompCount = comparisonStars.count { it.isSaturated }
        val validComparisons = comparisonStars.filter { !it.isSaturated && it.netFlux.isFinite() && it.netFlux > 0.0 }
        val compFluxSum = validComparisons.sumOf { it.netFlux }
        val driftX = targetStar.x - initialTargetX
        val driftY = targetStar.y - initialTargetY

        // SYN-454 & SYN-456: If differential mode is required but no unsaturated positive comparison stars remain, mark sample invalid (NaN)
        if (targetStar.isSaturated || !targetFlux.isFinite() || targetFlux <= 0.0 ||
            (requireDifferentialMode && (validComparisons.isEmpty() || validComparisons.size != comparisonStars.size || !compFluxSum.isFinite() || compFluxSum <= 0.0))) {
            return FramePhotometrySample(
                frameIndex = frameIndex,
                timestampMs = timestampMs,
                timeMinutes = timeMinutes,
                bjd = bjd,
                targetFlux = targetFlux,
                comparisonFlux = 0.0,
                relativeFlux = Double.NaN,
                normalizedFlux = Double.NaN,
                fluxError = Double.NaN,
                targetX = targetStar.x,
                targetY = targetStar.y,
                driftXPix = driftX,
                driftYPix = driftY,
                seeingFwhmPix = targetStar.fwhmPix,
                skyBackgroundAdu = targetStar.skyFluxPerPix,
                fluxErrorNullable = null,
                isNormalizedFluxValid = false,
                isDifferentialMode = requireDifferentialMode,
                isComparisonEnsembleValid = false,
                saturatedComparisonCount = saturatedCompCount
            )
        }

        val rawRatio = if (requireDifferentialMode) {
            targetFlux / compFluxSum
        } else {
            targetFlux
        }
        val baseline = referenceBaselineRatio
        val normalizedFlux = if (baseline.isFinite() && baseline > 0.0 && rawRatio.isFinite() && rawRatio > 0.0) {
            rawRatio / baseline
        } else {
            Double.NaN
        }

        // The reported fluxError belongs to relativeFlux (raw ratio), not
        // normalizedFlux (display baseline). Empirical tracking SNR is not a
        // calibrated per-point uncertainty. Require calibrated source errors.
        val totalFluxError: Double = if (targetStar.isSnrCalibrated && targetStar.snr.isFinite() && targetStar.snr > 0.0 && rawRatio.isFinite()) {
            val targetErr = 1.0 / targetStar.snr
            val compErr = if (requireDifferentialMode && compFluxSum > 0.0) {
                var allCompValid = true
                val compFluxVar = validComparisons.sumOf { s ->
                    if (s.isSnrCalibrated && s.snr.isFinite() && s.snr > 0.0) {
                        val sigmaFi = s.netFlux / s.snr
                        sigmaFi * sigmaFi
                    } else {
                        allCompValid = false
                        0.0
                    }
                }
                if (allCompValid && compFluxVar > 0.0) sqrt(compFluxVar) / compFluxSum else Double.NaN
            } else {
                0.0
            }
            if (compErr.isFinite()) {
                hypot(targetErr, compErr) * abs(rawRatio)
            } else {
                Double.NaN
            }
        } else {
            Double.NaN
        }

        return FramePhotometrySample(
            frameIndex = frameIndex,
            timestampMs = timestampMs,
            timeMinutes = timeMinutes,
            bjd = bjd,
            targetFlux = targetFlux,
            comparisonFlux = compFluxSum,
            relativeFlux = rawRatio,
            normalizedFlux = normalizedFlux,
            fluxError = totalFluxError,
            targetX = targetStar.x,
            targetY = targetStar.y,
            driftXPix = driftX,
            driftYPix = driftY,
            seeingFwhmPix = targetStar.fwhmPix,
            skyBackgroundAdu = targetStar.skyFluxPerPix,
            fluxErrorNullable = totalFluxError.takeIf { it.isFinite() && it > 0.0 },
            isNormalizedFluxValid = normalizedFlux.isFinite() && normalizedFlux > 0.0,
            isDifferentialMode = requireDifferentialMode,
            isComparisonEnsembleValid = !requireDifferentialMode || validComparisons.isNotEmpty(),
            saturatedComparisonCount = saturatedCompCount
        )
    }

    /**
     * Inverts a series of photometric points to detect exoplanetary transit parameters:
     * - Depth (ppm)
     * - Planetary radius (Earth radii) assuming host star radius
     * - SNR and Chi-Squared test vs Flat Line
     */
    fun invertTransitLightCurve(
        samples: List<FramePhotometrySample>,
        hostStarRadiusSolar: Double? = null
    ): TransitInversionResult {
        if (samples.size < 5) {
            return TransitInversionResult(
                depthPpm = 0.0,
                radiusEarth = null,
                snr = 0.0,
                chiSquared = Double.NaN,
                isDetected = false,
                chiSquaredAvailable = false,
                chiSquaredDof = 0
            )
        }

        val validSamples = samples.filter { it.isNormalizedFluxValid && it.isComparisonEnsembleValid && it.timeMinutes.isFinite() && it.normalizedFlux.isFinite() && it.normalizedFlux > 0.0 }
            .sortedBy { it.timeMinutes }.distinctBy { it.timeMinutes }
        if (validSamples.size < 5 || validSamples.map { it.isDifferentialMode }.distinct().size != 1) {
            return TransitInversionResult(
                depthPpm = 0.0,
                radiusEarth = null,
                snr = 0.0,
                chiSquared = Double.NaN,
                isDetected = false,
                chiSquaredAvailable = false,
                chiSquaredDof = 0
            )
        }

        val fluxes = validSamples.map { it.normalizedFlux }
        val errors = validSamples.map { it.fluxError }

        // Find minimum rolling average flux to locate transit bottom and compare against out-of-transit baseline
        val windowSize = (validSamples.size / 6).coerceIn(3, (validSamples.size - 2).coerceAtLeast(3).coerceAtMost(20))
        var minRollingFlux = Double.POSITIVE_INFINITY
        var minStartIdx = 0
        for (i in 0..fluxes.size - windowSize) {
            val avg = fluxes.subList(i, i + windowSize).average()
            if (avg < minRollingFlux) {
                minRollingFlux = avg
                minStartIdx = i
            }
        }
        val nOut = (fluxes.size - windowSize).coerceAtLeast(1)
        val outOfTransitSum = fluxes.sum() - fluxes.subList(minStartIdx, minStartIdx + windowSize).sum()
        val outOfTransitMean = outOfTransitSum / nOut

        // SYN-043: Relative transit depth MUST normalize by outOfTransitMean: (F_out - F_in) / F_out
        val depthRatio = if (outOfTransitMean > 0.0) {
            ((outOfTransitMean - minRollingFlux) / outOfTransitMean).coerceAtLeast(0.0)
        } else {
            0.0
        }
        val depthPpm = depthRatio * 1_000_000.0

        // Planet radius requires known host star radius: R_p = R_* * sqrt(depth) * (R_sun / R_earth)
        val radiusEarth = hostStarRadiusSolar?.takeIf { it.isFinite() && it > 0.0 }?.let { rStar ->
            rStar * sqrt(depthRatio) * com.synthesis.engine.physics.AstrophysicsConstants.R_SUN_PER_R_EARTH
        }

        // SYN-044: Chi-squared test vs 1-parameter flat baseline (meanOut) strictly over points
        // with valid positive finite measurement errors (NEVER impute missing errors with mean or emit 0.0 when absent).
        var chiSqFlat = 0.0
        var validErrorCount = 0
        val positiveErrors = mutableListOf<Double>()
        for (i in validSamples.indices) {
            val err = errors[i]
            if (err.isFinite() && err > 0.0) {
                val residual = fluxes[i] - outOfTransitMean
                chiSqFlat += (residual * residual) / (err * err)
                validErrorCount++
                positiveErrors.add(err)
            }
        }
        val chiSqDof = (validErrorCount - 1).coerceAtLeast(0)
        val chiSquaredAvailable = validErrorCount == validSamples.size && chiSqDof >= 1 && chiSqFlat.isFinite()
        val reducedChiSq = if (chiSquaredAvailable) {
            chiSqFlat / chiSqDof.toDouble()
        } else {
            Double.NaN
        }

        // Two-sample transit SNR combining formal relative error with empirical relative out-of-transit scatter
        val ootVar = if (nOut >= 2) {
            var sumSq = 0.0
            for (i in fluxes.indices) {
                if (i !in minStartIdx until (minStartIdx + windowSize)) {
                    val d = fluxes[i] - outOfTransitMean
                    sumSq += d * d
                }
            }
            sumSq / (nOut - 1).toDouble()
        } else 0.0
        val ootStd = sqrt(ootVar)
        val formalMeanError = if (positiveErrors.size == validSamples.size) sqrt(positiveErrors.map { it * it }.average()) else 0.0
        val effectiveSigma = maxOf(formalMeanError, ootStd)
        val depthAbs = (outOfTransitMean - minRollingFlux).coerceAtLeast(0.0)
        val snr = if (effectiveSigma > 0.0) {
            val seFactor = sqrt((1.0 / windowSize.toDouble()) + (1.0 / nOut.toDouble()))
            depthAbs / (effectiveSigma * seFactor)
        } else 0.0

        val isDetected = depthPpm.isFinite() && snr.isFinite() && depthPpm >= 800.0 && snr >= 4.0

        return TransitInversionResult(
            depthPpm = depthPpm,
            radiusEarth = radiusEarth,
            snr = snr,
            chiSquared = reducedChiSq,
            isDetected = isDetected,
            chiSquaredAvailable = chiSquaredAvailable,
            chiSquaredDof = chiSqDof
        )
    }

    /**
     * Executes the Box-fitting Least Squares (BLS) periodogram search to detect
     * periodic dips in the processed FITS or video light curve.
     */
    fun runPeriodicTransitAnalysis(
        samples: List<FramePhotometrySample>,
        minPeriodDays: Double? = null,
        maxPeriodDays: Double? = null,
        hostStarRadiusSolar: Double? = null,
        hostStarMassSolar: Double? = null,
        hostStarTeffK: Double? = null
    ): PeriodicTransitDetectionResult {
        return periodicEngine.analyzeSamples(
            samples = samples,
            minPeriodDays = minPeriodDays,
            maxPeriodDays = maxPeriodDays,
            hostStarRadiusSolar = hostStarRadiusSolar,
            hostStarMassSolar = hostStarMassSolar,
            hostStarTeffK = hostStarTeffK
        )
    }
}

data class TransitInversionResult(
    val depthPpm: Double,
    val radiusEarth: Double?,
    val snr: Double,
    val chiSquared: Double,
    val isDetected: Boolean,
    val chiSquaredAvailable: Boolean = chiSquared.isFinite() && chiSquared > 0.0,
    val chiSquaredDof: Int = 0
)
