package com.synthesis

import com.synthesis.domain.model.exoplanet.DipRecurrenceVerdict
import com.synthesis.domain.model.exoplanet.DipShapeClassification
import com.synthesis.domain.model.exoplanet.PhotometricDataPoint
import com.synthesis.domain.model.xilon.MastPhotometryPoint
import com.synthesis.engine.exoplanet.TransitDipScannerUtility
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class TransitDipScannerUtilityTest {

    private lateinit var scannerUtility: TransitDipScannerUtility

    @Before
    fun setUp() {
        scannerUtility = TransitDipScannerUtility()
    }

    @Test
    fun `phase folded dip retains morphology without claiming a chronological mono transit`() {
        val points = mutableListOf<MastPhotometryPoint>()
        val random = Random(42)

        for (i in -50..50) {
            val phase = i * 0.01 // -0.5 to +0.5
            val noise = (random.nextDouble() - 0.5) * 0.0006
            val inTransit = abs(phase) < 0.05
            val flux = if (inTransit) 1.0 - 0.0070 else 1.0
            points.add(
                MastPhotometryPoint(
                    phase = phase,
                    detrendedFlux = flux - 1.0 + noise,
                    modelFlux = flux - 1.0
                )
            )
        }

        val report = scannerUtility.scanForRecurringDips(
            ticId = "25155310",
            points = points,
            nominalPeriodDays = 3.288,
            expectedDurationHours = 3.4,
            sigmaThreshold = 3.5
        )

        assertEquals("25155310", report.ticId)
        assertTrue("Should detect at least 1 transit dip", report.totalDipsFound >= 1)
        assertNotNull("Primary dip should not be null", report.primaryDip)

        val primary = report.primaryDip!!
        assertTrue("Depth should be close to 7,000 ppm (was ${primary.depthPpm})", primary.depthPpm in 5500.0..8500.0)
        assertTrue("SNR should be strong (> 7.1 sigma, was ${primary.snrSigma})", primary.snrSigma > 7.1)
        assertTrue("Magnitude drop should be positive", primary.depthMagnitudeDelta > 0.0)
        assertTrue("DV residual noise must remain in ppm scale", report.noiseFloorPpm in 50.0..500.0)
        assertEquals(DipShapeClassification.U_SHAPED_TRANSIT, primary.shapeClassification)
        assertEquals(DipRecurrenceVerdict.IRREGULAR_NOISE_OR_STELLAR_VARIATION, report.recurrenceVerdict)
        assertNull(report.recurrencePeriodCandidateDays)
        assertFalse(primary.isPeriodicMatch)
    }

    @Test
    fun `scanForRecurringDips evaluates primary and secondary occultation dips`() {
        val points = mutableListOf<MastPhotometryPoint>()
        val random = Random(123)

        for (i in -100..100) {
            val phase = i * 0.005 // -0.5 to +0.5
            val noise = (random.nextDouble() - 0.5) * 0.0004
            val inPrimary = abs(phase) < 0.03
            val inSecondary = abs(phase - 0.5) < 0.03

            val flux = when {
                inPrimary -> 1.0 - 0.0080
                inSecondary -> 1.0 - 0.0018
                else -> 1.0
            }

            points.add(
                MastPhotometryPoint(
                    phase = phase,
                    detrendedFlux = flux - 1.0 + noise,
                    modelFlux = flux - 1.0
                )
            )
        }

        val report = scannerUtility.scanForRecurringDips(
            ticId = "388104525",
            points = points,
            nominalPeriodDays = 2.5,
            expectedDurationHours = 2.8,
            sigmaThreshold = 3.0
        )

        assertTrue("Should detect primary and secondary dips", report.totalDipsFound >= 2)
        assertEquals(DipRecurrenceVerdict.PRIMARY_AND_SECONDARY_OCCULTATION, report.recurrenceVerdict)
        assertNotNull(report.primaryDip)
        assertNotNull(report.secondaryDip)
        assertTrue(report.primaryDip!!.depthPpm > report.secondaryDip!!.depthPpm)
    }

    @Test
    fun `scanForRecurringDips handles flat light curve without dips`() {
        val points = mutableListOf<MastPhotometryPoint>()
        val random = Random(999)

        for (i in -50..50) {
            val phase = i * 0.01
            val noise = (random.nextDouble() - 0.5) * 0.0003
            points.add(
                MastPhotometryPoint(
                    phase = phase,
                    detrendedFlux = noise,
                    modelFlux = null
                )
            )
        }

        val report = scannerUtility.scanForRecurringDips(
            ticId = "99999999",
            points = points,
            nominalPeriodDays = 10.0,
            expectedDurationHours = 2.5,
            sigmaThreshold = 4.0
        )

        assertEquals(0, report.totalDipsFound)
        assertNull(report.primaryDip)
        assertEquals(DipRecurrenceVerdict.IRREGULAR_NOISE_OR_STELLAR_VARIATION, report.recurrenceVerdict)
    }

    @Test
    fun `scanForRecurringDips computes chronological odd-even depth consistency on time series`() {
        val random = Random(77)
        val timeSeries = (0..180).map { i ->
            val tDays = i * 0.03 // 5.4-day baseline
            val inDip1 = abs(tDays - 1.0) < 0.08
            val inDip2 = abs(tDays - 2.5) < 0.08
            val inDip3 = abs(tDays - 4.0) < 0.08
            val flux = if (inDip1 || inDip2 || inDip3) 1.0 - 0.0075 else 1.0
            PhotometricDataPoint(
                minuteOffset = tDays * 1440.0,
                bjdTime = 2460500.0 + tDays,
                relativeFlux = flux + (random.nextDouble() - 0.5) * 0.0004,
                fluxError = 0.0004
            )
        }

        val report = scannerUtility.scanForRecurringDips(
            ticId = "25155310",
            points = timeSeries,
            nominalPeriodDays = 1.5,
            expectedDurationHours = 3.5,
            sigmaThreshold = 3.5
        )

        assertEquals(3, report.totalDipsFound)
        assertEquals(DipRecurrenceVerdict.PERIODIC_TRANSIT_SERIES, report.recurrenceVerdict)
        assertNotNull("Chronological time series must compute odd/even ratio", report.oddEvenDepthRatio)
        assertTrue("Consistent planetary odd/even ratio must be near 1.0 (got ${report.oddEvenDepthRatio})", report.oddEvenDepthRatio!! in 0.85..1.15)
        assertTrue("Confidence score should be > 60%", report.overallConfidenceScore > 60.0)
    }

    @Test
    fun `invertTransitLightCurve respects empirical out-of-transit scatter when formal errors are tiny`() {
        val engine = com.synthesis.service.TelescopeVisionPhotometryEngine(
            com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine()
        )
        val random = Random(2026)
        // Flat noisy curve with real atmospheric scatter,
        // but artificially tiny formal photon error (1e-5)
        val samples = (0 until 40).map { i ->
            val scatter = (random.nextDouble() - 0.5) * 0.02
            val flux = 1.0 + scatter
            com.synthesis.domain.model.exoplanet.FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = i * 1000L,
                timeMinutes = i / 60.0,
                bjd = 2461000.0 + i / 86400.0,
                targetFlux = 10000.0 * flux,
                comparisonFlux = 10000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 1e-5,
                targetX = 100f,
                targetY = 100f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.5f,
                skyBackgroundAdu = 120.0
            )
        }

        val result = engine.invertTransitLightCurve(samples)
        assertFalse("Pure noisy flat curve must not trigger a false transit detection (SNR=${result.snr})", result.isDetected)
        assertTrue("Empirical scatter floor must keep SNR low (< 4.0, got ${result.snr})", result.snr < 4.0)
    }

    @Test
    fun `invertTransitLightCurve detects genuine transit with exact two-sample SNR`() {
        val engine = com.synthesis.service.TelescopeVisionPhotometryEngine(
            com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine()
        )
        // 48 samples -> windowSize = 48 / 6 = 8, nOut = 40
        val samples = (0 until 48).map { i ->
            val inDip = i in 20..27 // exactly 8 frames in transit, 40 out of transit
            val flux = if (inDip) 0.990 else 1.000
            com.synthesis.domain.model.exoplanet.FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = i * 1000L,
                timeMinutes = i / 60.0,
                bjd = 2461000.0 + i / 86400.0,
                targetFlux = 10000.0 * flux,
                comparisonFlux = 10000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 0.001,
                targetX = 100f,
                targetY = 100f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.5f,
                skyBackgroundAdu = 120.0
            )
        }

        val result = engine.invertTransitLightCurve(samples, hostStarRadiusSolar = 1.0)
        // Exact two-sample SE = 0.001 * sqrt(1/8 + 1/40) = 0.001 * sqrt(0.15) = 0.000387298
        // Exact SNR = 0.010 / 0.000387298 = 25.8199 sigma (vs naive 1-sample 28.284 sigma)
        assertTrue("Genuine 1% transit must be detected", result.isDetected)
        assertEquals(10_000.0, result.depthPpm, 50.0)
        assertEquals(25.82, result.snr, 0.25)
    }
}
