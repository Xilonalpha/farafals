package com.synthesis

import com.synthesis.domain.model.exoplanet.TtvObservedTransit
import com.synthesis.engine.exoplanet.TtvInversionEngine
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class TtvJointRegressionTest {
    @Test fun unevenWeightedSamplingRecoversJointTrendAndSinusoidWithoutClipping() {
        val epochs = listOf(0, 1, 3, 7, 8, 12, 14, 17, 22, 23, 24, 30)
        val primary = 2.0
        val superPeriod = 6.0 * (150.0 / 6.0).pow(55.0 / 80.0)
        val transits = epochs.mapIndexed { i, e ->
            val t = e * primary
            val residual = 19.0 + 1.7 * e + 2.5 * cos(2 * PI * t / superPeriod) + 4.0 * sin(2 * PI * t / superPeriod)
            TtvObservedTransit(e, 2458000.0 + t + residual / 1440.0, residual, 0.1 + (i % 5) * 0.4)
        }
        val fit = TtvInversionEngine().analyzeTtvResiduals("synthetic regression", primary, 2.0, 1.0, 1.0, 5600.0, transits)
        assertEquals(superPeriod, fit.superPeriodDays, 1e-10)
        assertEquals(hypot(2.5, 4.0), fit.ttvAmplitudeMinutes, 1e-10)
        assertEquals(fit.linearEphemerisChiSquared!!, fit.scannedPeriodDeltaChiSquared!!, 1e-8)
        assertTrue(fit.isModelHypothesisDegenerate)
    }
}
