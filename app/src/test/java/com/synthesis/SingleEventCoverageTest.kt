package com.synthesis

import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.domain.model.exoplanet.TransitDetectionClass
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import org.junit.Assert.*
import org.junit.Test

class SingleEventCoverageTest {
    private val engine = PeriodicTransitAnalysisEngine()
    private fun samples(n: Int = 60, dip: IntRange, splitAt: Int? = null,
                        depth: Double = 0.0154, sigma: Double = 0.007): List<FramePhotometrySample> =
        (0 until n).map { i ->
            val t = i / 720.0 + if (splitAt != null && i >= splitAt) 0.15 else 0.0
            val f = if (i in dip) 1.0 - depth else 1.0
            FramePhotometrySample(i.toLong(), (t*86400000).toLong(), t*1440, 2460000.0+t,
                f,1.0,f,f,sigma,0f,0f,0f,0f,0f,0.0)
        }

    @Test fun bracketedDipLongerThanOneThirdIsRecovered() {
        val result = engine.analyzeSamples(samples(dip = 15..44))
        assertEquals(TransitDetectionClass.SINGLE_EVENT_DIP, result.detectionClass)
        assertEquals("BRACKETED_SEARCH", result.singleEventCoverage)
        assertTrue(result.signalToNoiseRatio >= 7.1)
        assertEquals(15400.0, result.transitDepthPpm, 1e-6)
        assertEquals(58.0 / 60.0, result.transitDurationHours, 1e-6)
        assertFalse(result.isPeriodicCandidate)
        assertFalse(result.isAstrophysicallyConfirmed)
        assertNull(result.detectedPeriodDaysNullable)
    }

    @Test fun partialIngressAtLastSampleNotPromotedAsFullEvent() {
        val r = engine.analyzeSamples(samples(dip = 30..59, depth = 0.0154))
        assertEquals(TransitDetectionClass.NONE, r.detectionClass)
        assertTrue(r.singleEventCoverage in listOf("NO_BRACKETED_WINDOW", "BRACKETED_SEARCH"))
        assertNull(r.detectedPeriodDaysNullable)
    }

    @Test fun transitCrossingGapHasNoBracketedCoverage() {
        val r = engine.analyzeSamples(samples(dip = 15..44, splitAt = 30))
        assertEquals(TransitDetectionClass.NONE, r.detectionClass)
    }

    @Test fun lowContrastAndFlatRemainNegative() {
        assertEquals(TransitDetectionClass.NONE, engine.analyzeSamples(samples(dip = 15..44, depth=0.005)).detectionClass)
        assertEquals(TransitDetectionClass.NONE, engine.analyzeSamples(samples(dip = 15..44, depth=0.0)).detectionClass)
    }
    @Test fun targetedPeriodicWindowsMayContainMostlyInTransitCadences() {
        // Three observing nights deliberately concentrated around transit;
        // a phase width of 0.06 is physical despite >1/3 sampled in transit.
        val points = (0 until 3).flatMap { epoch ->
            (0 until 24).map { j ->
                val t = epoch + (j - 12) * 0.004
                val flux = if (j in 5..19) 0.98 else 1.0
                FramePhotometrySample((epoch*24+j).toLong(), (t*86400000).toLong(), t*1440,
                    2460000.1+t, flux, 1.0, flux, flux, 0.001, 0f,0f,0f,0f,0f,0.0)
            }
        }
        val r = engine.analyzeSamples(points, minPeriodDays = 0.95, maxPeriodDays = 1.05)
        assertEquals(TransitDetectionClass.PERIODIC_CANDIDATE, r.detectionClass)
        assertTrue(r.distinctTransitEpochsCount >= 2)
        assertFalse(r.isAstrophysicallyConfirmed)
        assertTrue(r.transitDepthPpm > 15000.0)
    }

}
