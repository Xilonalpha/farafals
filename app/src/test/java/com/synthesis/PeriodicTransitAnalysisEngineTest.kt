package com.synthesis

import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import com.synthesis.service.TelescopeVisionPhotometryEngine
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class PeriodicTransitAnalysisEngineTest {

    private lateinit var engine: PeriodicTransitAnalysisEngine
    private lateinit var photometryEngine: TelescopeVisionPhotometryEngine

    @Before
    fun setUp() {
        engine = PeriodicTransitAnalysisEngine()
        photometryEngine = TelescopeVisionPhotometryEngine(engine)
    }

    @Test
    fun testPeriodicTransitDetection_knownPeriodAndDepth() {
        // 6-day photometric baseline, P = 1.5 d, duration = 2.4 h (0.1 d), depth = 12,000 ppm
        val truePeriod = 1.5
        val transitDuration = 0.1
        val depth = 0.012

        val samples = mutableListOf<FramePhotometrySample>()
        var t = 0.0
        val tMax = 6.0
        val dt = 0.015
        var idx = 0L

        while (t <= tMax) {
            val phaseInPeriod = t % truePeriod
            val isInTransit = phaseInPeriod < transitDuration
            val flux = (if (isInTransit) 1.0 - depth else 1.0) + 0.0004 * sin(t * 50.0)
            samples.add(
                FramePhotometrySample(
                    frameIndex = idx++,
                    timestampMs = (t * 86_400_000.0).toLong(),
                    timeMinutes = t * 1440.0,
                    bjd = 2460000.0 + t,
                    targetFlux = flux * 50_000.0,
                    comparisonFlux = 100_000.0,
                    relativeFlux = flux,
                    normalizedFlux = flux,
                    fluxError = 0.0008,
                    targetX = 100f,
                    targetY = 100f,
                    driftXPix = 0f,
                    driftYPix = 0f,
                    seeingFwhmPix = 2.4f,
                    skyBackgroundAdu = 15.0
                )
            )
            t += dt
        }

        val result = engine.analyzeSamples(
            samples = samples,
            minPeriodDays = 0.5,
            maxPeriodDays = 3.0,
            hostStarRadiusSolar = 1.0,
            hostStarMassSolar = 1.0
        )

        // SYN-209: Photometric BLS detection yields PERIODIC_CANDIDATE, never astrophysical confirmation alone
        assertTrue("Periodic transit candidate should be detected", result.isPeriodicCandidate)
        assertFalse("Photometric BLS alone must NOT mark astrophysical isTransitConfirmed=true", result.isTransitConfirmed)
        assertEquals(com.synthesis.domain.model.exoplanet.TransitDetectionClass.PERIODIC_CANDIDATE, result.detectionClass)
        val periodError = abs(result.detectedPeriodDays - truePeriod) / truePeriod
        assertTrue("Detected period (${result.detectedPeriodDays}) should match $truePeriod within 5%", periodError < 0.05)
        assertTrue("Depth should be close to 12,000 ppm (got ${result.transitDepthPpm})", result.transitDepthPpm in 9000.0..15000.0)
        assertTrue("SNR must be >= 7.1 (got ${result.signalToNoiseRatio})", result.signalToNoiseRatio >= 7.1)
        assertEquals(samples.size, result.phaseFoldedPointsCount)
    }

    @Test
    fun testFlatLine_noPeriodicTransitDetected() {
        val samples = (0..100).map { i ->
            val t = i * 0.02
            val flux = 1.0 + (0.0002 * (i % 3 - 1))
            FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = (t * 86_400_000.0).toLong(),
                timeMinutes = t * 1440.0,
                bjd = 2460000.0 + t,
                targetFlux = flux * 50_000.0,
                comparisonFlux = 100_000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 0.0005,
                targetX = 50f,
                targetY = 50f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.0f,
                skyBackgroundAdu = 10.0
            )
        }

        val result = engine.analyzeSamples(samples)
        assertFalse("Flat light curve must NOT confirm a transit (SNR=${result.signalToNoiseRatio})", result.isTransitConfirmed)
        assertFalse("Flat light curve must NOT flag a periodic candidate", result.isPeriodicCandidate)
    }

    @Test
    fun testFramePhotometrySampleAnalysisViaTelescopeEngine() {
        val samples = (0..120).map { i ->
            val t = i * 0.025
            val inTransit = (t % 1.0) < 0.06
            val flux = if (inTransit) 0.985 else 1.0 + ((i % 3 - 1) * 0.0002)
            FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = (t * 86_400_000.0).toLong(),
                timeMinutes = t * 1440.0,
                bjd = 2460000.0 + t,
                targetFlux = flux * 50_000.0,
                comparisonFlux = 100_000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 0.001,
                targetX = 100f,
                targetY = 100f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.4f,
                skyBackgroundAdu = 15.0
            )
        }

        val result = photometryEngine.runPeriodicTransitAnalysis(samples, minPeriodDays = 0.5, maxPeriodDays = 1.6)
        assertTrue("Should detect periodic transit candidate on FramePhotometrySample", result.isPeriodicCandidate)
        assertFalse("Photometry alone must NOT set isTransitConfirmed=true (SYN-209)", result.isTransitConfirmed)
        assertTrue("Period should be near 1.0 day (got ${result.detectedPeriodDays})", abs(result.detectedPeriodDays - 1.0) < 0.1)
    }

    @Test
    fun testUniformFluxArrayAnalysisAndEmptyBufferSafety() {
        val fluxes = (0 until 60).map { i ->
            if (i in 25..31) 0.988 else 1.0 + ((i % 3 - 1) * 0.0002)
        }
        val res = engine.analyzePeriodicity(fluxes)
        assertTrue("Box filter must detect single dip in flux series", res.isSingleEventDetected)
        assertFalse("Timeless flux array must NOT confirm periodicity", res.isPeriodicCandidate)
        assertFalse("Timeless flux array must NOT set isTransitConfirmed", res.isTransitConfirmed)
        assertEquals(com.synthesis.domain.model.exoplanet.TransitDetectionClass.SINGLE_EVENT_DIP, res.detectionClass)
        assertNull("Period must be null when timestamps are absent", res.detectedPeriodDaysNullable)
        assertEquals("Period must remain 0.0 when timestamps are absent", 0.0, res.detectedPeriodDays, 1e-9)

        // Verify TelescopeVisionPhotometryEngine handles empty / invalid buffers safely
        assertTrue(photometryEngine.detectStars(FloatArray(0), 0, 0).isEmpty())
    }
}
