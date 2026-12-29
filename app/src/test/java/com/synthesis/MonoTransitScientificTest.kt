package com.synthesis

import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import com.synthesis.engine.exoplanet.MonoTransitHunterEngine
import com.synthesis.engine.exoplanet.PublishedMonoTransitInputs
import com.synthesis.engine.physics.AstrophysicsConstants
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class MonoTransitScientificTest {
    private val engine = MonoTransitHunterEngine(ExoplanetCandidateFinder())

    private fun inversion(depth: Double = 10_000.0, duration: Double = 13.0,
                          b: Double = 0.0, epoch: Double? = null) =
        engine.analyzeSingleTransit(
            "TEST", "Mathematical test vector", "", epoch, duration, depth, 5772.0, 1.0, 1.0,
            null, null, impactParameter = b
        )

    @Test fun publishedCaseShowsWhyTheCircularValueIsOnlyAReference() {
        val x = PublishedMonoTransitInputs.toi2180(engine)
        assertEquals("298663873", x.ticId)
        assertEquals("s0019", x.sector)
        assertEquals(1830.7652, x.epochBtjd!!, 1e-8)
        assertEquals(24.096, x.transitDurationHours, 1e-12)
        assertEquals(4766.0, x.transitDepthPpm, 1e-9)
        assertEquals("https://doi.org/10.3847/1538-3881/ac415b", x.sourceUrl)
        assertEquals("NO_PROPAGATED_UNCERTAINTY", x.uncertaintyStatus)
        // The published 260.79 d result uses RV and transit evidence and is not given to the inverter.
        assertEquals(492.14, x.circularEstimatedPeriodDays, 0.03)
        assertTrue(x.circularEstimatedPeriodDays - 260.79 > 200.0)
    }

    @Test fun independentDensityAndTimeScalingMatchTheShortArcInversion() {
        val b = 0.45
        val x = inversion(b = b)
        // Independent reduction: P = pi^2 G rho_* T14^3 / (3 C^3).
        val chord = sqrt(1.1.pow(2) - b.pow(2))
        val t = 13.0 * 3600.0
        val rho = AstrophysicsConstants.M_SUN_KG / (4.0 * PI / 3.0 * AstrophysicsConstants.R_SUN_M.pow(3))
        val seconds = PI * PI * AstrophysicsConstants.G_CONST * rho * t.pow(3) / (3.0 * chord.pow(3))
        assertEquals(seconds / 86400.0, x.circularEstimatedPeriodDays, 1e-10)
        assertEquals(x.circularEstimatedPeriodDays * 8.0, inversion(duration = 26.0, b = b).circularEstimatedPeriodDays, 1e-9)
        val scaledA = x.semiMajorAxisAu * AstrophysicsConstants.AU_METERS / AstrophysicsConstants.R_SUN_M
        val exactSeconds = seconds / PI * asin(chord / sqrt(scaledA.pow(2) - b.pow(2)))
        assertEquals(exactSeconds / t - 1.0, x.circularGeometryDurationRelativeDifference!!, 1e-12)
    }

    @Test fun grazingOutsideTheDepthInversionModelAndUnphysicalOrbitFailClosed() {
        inversion(b = 0.9) // Fully superimposed at second/third contact limit.
        assertThrows(IllegalArgumentException::class.java) { inversion(b = 0.95) }
        assertThrows(IllegalArgumentException::class.java) { inversion(b = 1.15) }
        assertThrows(IllegalArgumentException::class.java) { inversion(duration = 0.01) }
        assertThrows(IllegalArgumentException::class.java) { inversion(depth = 1_000_000.0) }
        assertThrows(IllegalArgumentException::class.java) { inversion(epoch = Double.NaN) }
    }

    @Test fun missingEpochAndMagnitudeAreNotZeroFilled() {
        val x = inversion()
        assertNull(x.epochBtjd)
        assertNull(x.apparentMagV)
        assertNull(x.sourceUrl)
        assertEquals(-10.0, inversion(epoch = -10.0).epochBtjd!!, 0.0)
    }
}
