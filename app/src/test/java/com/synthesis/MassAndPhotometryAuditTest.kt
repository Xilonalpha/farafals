package com.synthesis

import com.synthesis.data.repository.isStrictResearchJsonObject
import com.synthesis.engine.exoplanet.AtmosphericTsmEngine
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import com.synthesis.engine.xilon.RomanPointLens
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class MassAndPhotometryAuditTest {
    private val tsm = AtmosphericTsmEngine(ExoplanetCandidateFinder())
    private fun score(provenance: String?, mass: Double? = 7.0, starTemp: Double = 3500.0) =
        tsm.calculateAtmosphericScore("Synthetic control", "1", 2.5, mass, 500.0, 0.5,
            10.0, 9.5, starTemp, provenance, 1.0, -0.5)

    @Test fun unverifiedMassRangesAndScenarioRemainDistinct() {
        for (invalidTrust in listOf(null, "unverified mass", "unspecified relation", "Msini")) {
            val result = score(invalidTrust)
            assertTrue(result.tsmScore.isNaN())
            assertTrue(result.atmosphericScaleHeightKm.isNaN())
            assertTrue(result.thresholdRelativeIndex.isNaN())
            assertEquals(7.0, result.planetMassEarth, 0.0) // input preserved for traceability
        }
        val measured = score("Mass")
        assertEquals(56.25, measured.tsmScore, 1e-10)
        assertEquals(62.5, measured.thresholdRelativeIndex, 1e-10)
        assertEquals(1.0, requireNotNull(measured.massUncertaintyUpperEarth), 0.0)
        assertEquals(-0.5, requireNotNull(measured.massUncertaintyLowerEarth), 0.0)
        assertTrue(score("M-R relationship").isMassEstimated)
        assertTrue(score(null, null).isMassEstimated)
        val manual = score("MANUAL_ASSUMPTION")
        assertEquals(56.25, manual.tsmScore, 1e-10)
        assertEquals("MANUAL_ASSUMPTION_NOT_A_MEASUREMENT", manual.massProvenance)
        assertTrue(manual.thresholdRelativeIndex.isNaN())
        assertTrue(measured.jwstRecommendation.contains("nu confirmă detectabilitatea"))
        assertTrue(score("Mass", Double.POSITIVE_INFINITY).tsmScore.isNaN())
    }

    @Test fun emissionAtSevenPointFiveMicrometresMatchesIndependentDecimalPlanckRatio() {
        // Decimal SI oracle: ratio expm1(h*c / λ*k*Tstar) / expm1(h*c / λ*k*550 K),
        // then 4.29e6 * radiusRatio^2 * 10^(-9.5/5); nominal radii 6378100 and 695700000 m.
        assertEquals(2.6117301097122416, requireNotNull(score("Msini").esmScore), 2e-12)
        assertEquals(6.808809728243855, requireNotNull(score("Msini", starTemp = 1800.0).esmScore), 2e-12)
        assertNull(score("Mass", starTemp = Double.NaN).esmScore)
    }

    @Test fun romanWeightsAndChiSquareAreStableOverCommonFluxUnitRescaling() {
        val samples = List(46) { i ->
            val t = 100.0 + i / 3.0
            val amp = RomanPointLens.magnification(hypot(0.3, (t - 107.5) / 2.0))
            RomanPointLens.Sample(t, 0.8 * amp + 0.2 + 0.002 * sin(i.toDouble()), 0.02 + (i % 7) * 0.003)
        }
        val ref = requireNotNull(RomanPointLens.fit(samples, 1.0, 4.0))
        for (scale in listOf(1e-180, 1e180)) {
            val fit = requireNotNull(RomanPointLens.fit(samples.map {
                it.copy(flux = it.flux * scale, error = it.error * scale)
            }, 1.0, 4.0))
            assertEquals(ref.peakDay, fit.peakDay, 1e-7)
            assertEquals(ref.einsteinDays, fit.einsteinDays, 1e-7)
            assertEquals(ref.impact, fit.impact, 1e-7)
            assertEquals(ref.source, fit.source / scale, 1e-7)
            assertEquals(ref.blend, fit.blend / scale, 1e-7)
            assertEquals(ref.chi2, fit.chi2, 1e-8)
            assertEquals(ref.flatChi2, fit.flatChi2, 1e-7)
        }
    }

    @Test fun manualResearchEnvelopeRejectsNonJsonAndNonObjectWithoutClaimingProvenance() {
        assertTrue(isStrictResearchJsonObject("""{"origin":"user-declared","value":2}"""))
        assertTrue(isStrictResearchJsonObject("{}"))
        listOf("", "[]", "true", "{origin:1}", """{"value":NaN}""", """{"x":1}{"x":2}""").forEach {
            assertFalse("not a strict research envelope: $it", isStrictResearchJsonObject(it))
        }
    }
}
