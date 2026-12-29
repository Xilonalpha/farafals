package com.synthesis

import com.synthesis.data.local.entity.ObservationEntity
import com.synthesis.domain.model.Measurement
import com.synthesis.domain.model.Observation
import com.synthesis.domain.model.ObservationType
import com.synthesis.domain.model.exoplanet.DetectedStar
import com.synthesis.domain.model.exoplanet.LiveObservationSession
import com.synthesis.domain.model.exoplanet.PhotometricDataPoint
import com.synthesis.domain.model.exoplanet.TidalOceanRegime
import com.synthesis.engine.anomaly.AnomalyDetector
import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import com.synthesis.service.AavsoEtdReportGenerator
import com.synthesis.service.TelescopeVisionPhotometryEngine
import com.synthesis.ui.components.exoplanet.PaczynskiMicrolensingPhysics
import com.synthesis.ui.components.exoplanet.suggestHeuristicInstrumentLabel
import com.synthesis.ui.screens.formatTidalOceanRegimeBadge
import org.junit.Assert.*
import org.junit.Test

/**
 * Regression suite for Audit v36 Lots 41–48 (SYN-401..SYN-480).
 * Verifies anomaly statistics, microlensing/tidal/JWST labels, black hole binary context gating,
 * CCD photometry SNR/saturation/tracking/differential modes, and AAVSO/ETD export invariants.
 */
class AuditV36Lots41To48Test {

    // =========================================================================
    // Lot 41 (SYN-401..404): AnomalyDetector small-n LOO, threshold & scale-invariance
    // =========================================================================

    @Test
    fun syn401_syn402_smallSampleOutlierDetectedAndThresholdsUnified() {
        val detector = AnomalyDetector()
        val values = listOf(10.0, 10.1, 9.9, 10.0, 25.0)
        val observations = values.mapIndexed { idx, v ->
            Observation(
                id = "obs-$idx",
                investigationId = "inv-1",
                sourceId = "MAST",
                sourceName = "TESS",
                entity = "TIC 12345",
                timestamp = 1700000000000L + idx * 1000L,
                location = null,
                measurement = Measurement(value = v, unit = "ppm"),
                rawData = "{}",
                normalizedData = "{}",
                uncertainty = 0.05f,
                observationType = ObservationType.ASTRONOMICAL
            )
        }
        val entities = values.mapIndexed { idx, v ->
            ObservationEntity(
                id = "obs-$idx",
                investigationId = "inv-1",
                sourceId = "MAST",
                sourceName = "TESS",
                entity = "TIC 12345",
                timestamp = 1700000000000L + idx * 1000L,
                latitude = null,
                longitude = null,
                altitude = null,
                value = v,
                unit = "ppm",
                expectedValue = null,
                deviation = null,
                rawData = "{}",
                normalizedData = "{}",
                uncertainty = 0.05f,
                observationType = ObservationType.ASTRONOMICAL.name
            )
        }

        val anomalies = detector.detectAnomalies(observations)
        val entityIds = detector.detectAnomaliesEntities(entities)

        assertTrue("SYN-401: n=5 clear outlier (25.0 vs ~10.0) must be detected via LOO", anomalies.any { it.observationId == "obs-4" })
        assertEquals(
            "SYN-402: detectAnomalies and detectAnomaliesEntities must use identical threshold and detect the same IDs",
            anomalies.map { it.observationId }.toSet(),
            entityIds.toSet()
        )
    }

    @Test
    fun syn403_syn404_sameReferenceDeviationAndTinyScaleInvariance() {
        val detector = AnomalyDetector()
        val tinyValues = listOf(0.99e-12, 1.01e-12, 0.98e-12, 1.02e-12, 5.0e-12)
        val tinyObs = tinyValues.mapIndexed { idx, v ->
            Observation(
                id = "tiny-$idx",
                investigationId = "inv-tiny",
                sourceId = "GAIA",
                sourceName = "Gaia",
                entity = "Source",
                timestamp = 1700000000000L + idx,
                location = null,
                measurement = Measurement(value = v, unit = "W/m2", expectedValue = 1.0e-12),
                rawData = "{}",
                normalizedData = "{}",
                uncertainty = 0.0f,
                observationType = ObservationType.ASTRONOMICAL
            )
        }
        val anomalies = detector.detectAnomalies(tinyObs)
        assertTrue("SYN-404: Scale-invariant epsilon must detect outlier at 1e-12 scale", anomalies.any { it.observationId == "tiny-4" })
        val outlier = anomalies.first { it.observationId == "tiny-4" }
        assertEquals("SYN-403: expectedValue and deviation must match observed - reference", outlier.observedValue - outlier.expectedValue, outlier.deviation, 1e-24)
    }

    // =========================================================================
    // Lot 42 (SYN-408, SYN-412, SYN-413): Microlensing sign, Tidal badges, JWST heuristic label
    // =========================================================================

    @Test
    fun syn408_microlensingAstronomicalDeltaMagIsNegativeWhenBrightening() {
        val amp = 10.0 // 10x brightening => Δm = -2.5 mag
        val deltaM = PaczynskiMicrolensingPhysics.astronomicalDeltaMagnitude(amp)
        assertEquals(-2.5, deltaM, 1e-9)
        assertTrue("Astronomical Δm must be negative for magnification A > 1", deltaM < 0.0)
    }

    @Test
    fun syn412_tidalOceanRegimeBadgesAreAllDistinct() {
        val labels = TidalOceanRegime.entries.map { formatTidalOceanRegimeBadge(it).first }
        assertEquals("SYN-412: Every TidalOceanRegime must map to a distinct badge label", labels.size, labels.toSet().size)
        assertTrue(labels.all { it.contains("SCENARIU MODELAT", ignoreCase = true) })
    }

    @Test
    fun syn413_jwstInstrumentLabelDisclosesEtcVerification() {
        val labelHigh = suggestHeuristicInstrumentLabel(tsmScore = 120.0, esmScore = 25.0)
        val labelLow = suggestHeuristicInstrumentLabel(tsmScore = 20.0, esmScore = 2.0)
        assertTrue("SYN-413: Must explicitly disclose ETC verification", labelHigh.contains("ETC"))
        assertTrue("SYN-413: Must explicitly disclose ETC verification", labelLow.contains("ETC"))
    }

    // =========================================================================
    // Lot 43 (SYN-430): Isolated BH must NOT fabricate binary merger GW frequency/radiated mass
    // =========================================================================

    @Test
    fun syn430_blackHoleBinaryGwMetricsNullForIsolatedTargetAndFiniteForBinary() {
        val engine = BlackHoleRelativityEngine()
        val targets = engine.getBenchmarkBlackHoles()
        val isolated = targets.first { !it.isBinaryMergerContext }
        val isolatedProfile = engine.computeRelativisticProfile(isolated)
        assertNull("SYN-430: Isolated BH must have null GW chirp frequency", isolatedProfile.sourceFrameSchwarzschildIscoScaleHz)
        assertNull("SYN-430: Isolated BH must have null radiated GW mass", isolatedProfile.gravitationalWaveRadiatedMassSolar)

        val binary = targets.first { it.isBinaryMergerContext }
        val binaryProfile = engine.computeRelativisticProfile(binary)
        assertNotNull("SYN-430: Binary merger context must compute GW chirp frequency", binaryProfile.sourceFrameSchwarzschildIscoScaleHz)
        assertNotNull("SYN-430: Binary merger context must compute radiated GW mass", binaryProfile.gravitationalWaveRadiatedMassSolar)
        assertTrue(binaryProfile.sourceFrameSchwarzschildIscoScaleHz!! > 0.0)
    }

    // =========================================================================
    // Lots 45–46 (SYN-450..456): TelescopeVisionPhotometryEngine calibration & saturation
    // =========================================================================

    @Test
    fun syn451_syn452_ccdGainSnrCalibrationAndCustomBitDepthSaturation() {
        val engine = TelescopeVisionPhotometryEngine(PeriodicTransitAnalysisEngine())
        val width = 64
        val height = 64
        val pixels = FloatArray(width * height) { 500f }
        // Place a bright 12-bit saturated star (peak = 4095 ADU) at (32, 32)
        for (dy in -4..4) {
            for (dx in -4..4) {
                val r2 = (dx * dx + dy * dy).toFloat()
                pixels[(32 + dy) * width + (32 + dx)] = 500f + 3595f * kotlin.math.exp(-r2 / 4f)
            }
        }
        pixels[32 * width + 32] = 4095f

        val star12Bit = engine.computeStarDetails(
            id = 1,
            peakX = 32,
            peakY = 32,
            pixels = pixels,
            width = width,
            height = height,
            bgMedian = 500f,
            bgSigma = 5f,
            gainElectronsPerAdu = 1.5,
            readNoiseElectrons = 3.0,
            saturationLimitAdu = 4095f
        )!!
        assertTrue("SYN-452: 12-bit star at 4095 ADU must be flagged saturated", star12Bit.isSaturated)
        assertTrue("SYN-451: Calibrated gain must mark isSnrCalibrated=true", star12Bit.isSnrCalibrated)

        val starUncalibrated = engine.computeStarDetails(
            id = 2,
            peakX = 32,
            peakY = 32,
            pixels = pixels,
            width = width,
            height = height,
            bgMedian = 500f,
            bgSigma = 5f,
            gainElectronsPerAdu = null,
            saturationLimitAdu = 65535f
        )!!
        assertFalse("SYN-452: 16-bit threshold must not mark 4095 ADU saturated", starUncalibrated.isSaturated)
        assertFalse("SYN-451: Missing gain must mark isSnrCalibrated=false", starUncalibrated.isSnrCalibrated)
    }

    @Test
    fun syn454_syn455_syn456_differentialDropoutAndZeroSnrYieldNaN() {
        val engine = TelescopeVisionPhotometryEngine(PeriodicTransitAnalysisEngine())
        val targetOk = DetectedStar(
            id = 1, x = 32f, y = 32f, peakAdu = 10000f, fwhmPix = 3.0f,
            totalFlux = 50000.0, skyFluxPerPix = 500.0, netFlux = 40000.0, snr = 100.0, isSaturated = false
        )
        val saturatedComp = DetectedStar(
            id = 2, x = 10f, y = 10f, peakAdu = 65535f, fwhmPix = 3.0f,
            totalFlux = 200000.0, skyFluxPerPix = 500.0, netFlux = 180000.0, snr = 200.0, isSaturated = true
        )

        // SYN-454 & SYN-456: All comparison stars are saturated -> differential mode must return NaN
        val dropoutSample = engine.processFramePhotometry(
            frameIndex = 1,
            timestampMs = 1700000000000L,
            timeMinutes = 1.0,
            bjd = 2460218.5,
            targetStar = targetOk,
            comparisonStars = listOf(saturatedComp),
            referenceBaselineRatio = 0.5,
            initialTargetX = 32f,
            initialTargetY = 32f,
            requireDifferentialMode = true
        )
        assertFalse("SYN-454/456: Saturated comparison star must invalidate differential sample", dropoutSample.isNormalizedFluxValid)
        assertTrue("SYN-454: normalizedFlux must be NaN when comparison ensemble drops out", dropoutSample.normalizedFlux.isNaN())
        assertEquals(1, dropoutSample.saturatedComparisonCount)

        // SYN-455: Target with SNR <= 0 must emit NaN fluxError (never 0.0)
        val zeroSnrTarget = targetOk.copy(snr = 0.0)
        val validComp = saturatedComp.copy(isSaturated = false, peakAdu = 15000f)
        val zeroSnrSample = engine.processFramePhotometry(
            frameIndex = 2,
            timestampMs = 1700000010000L,
            timeMinutes = 2.0,
            bjd = 2460218.51,
            targetStar = zeroSnrTarget,
            comparisonStars = listOf(validComp),
            referenceBaselineRatio = 0.25,
            initialTargetX = 32f,
            initialTargetY = 32f,
            requireDifferentialMode = true
        )
        assertTrue("SYN-455: fluxError must be NaN when target SNR <= 0", zeroSnrSample.fluxError.isNaN())
    }

    // =========================================================================
    // Lot 47 (SYN-471..479): AAVSO / ETD export strict calibration & edge cases
    // =========================================================================

    @Test
    fun syn471_syn472_syn473_syn475_aavsoStrictValidationAndShortDurationSafety() {
        val generator = AavsoEtdReportGenerator()
        val points = listOf(
            PhotometricDataPoint(0.0, 2460218.3590, 1.0000, 0.0011),
            PhotometricDataPoint(0.5, 2460218.3593, 0.9960, 0.0011)
        )
        val baseSession = LiveObservationSession(
            candidateName = "TOI-1895.01",
            observerName = "Observer Name",
            aavsoObserverCode = "",
            isRealImportedData = true,
            timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB,
            comparisonStarName = "TYC 1234-1",
            comparisonStarMag = 10.5,
            dataPoints = points
        )

        var blockedBlankCode = false
        try {
            generator.generateAavsoReport(baseSession)
        } catch (e: IllegalArgumentException) {
            blockedBlankCode = true
        }
        assertTrue("SYN-472: Official AAVSO export must reject blank OBSCODE", blockedBlankCode)

        val validSession = baseSession.copy(aavsoObserverCode = "LYNO", isInstrumentalFluxRatioCalibrated = false)
        val difReport = generator.generateAavsoReport(validSession)
        assertTrue("SYN-471: Uncalibrated comparison must emit DIF", difReport.contains(",DIF,"))
        assertFalse("SYN-475: Must not fabricate USER_CHART", difReport.contains("USER_CHART"))
        assertTrue("SYN-475: Missing chart must emit 'na'", difReport.contains(",na,"))

        val etdReport = generator.generateEtdReport(validSession)
        assertTrue("SYN-473: Short duration ETD report must succeed cleanly", etdReport.isNotBlank())
        assertFalse("SYN-478: Must not claim external submission proof", etdReport.contains("SUBMITTED_TO_ETD"))
    }
}
