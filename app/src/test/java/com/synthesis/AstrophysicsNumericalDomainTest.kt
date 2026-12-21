package com.synthesis

import com.synthesis.engine.physics.AstrophysicsConstants as Physics
import org.junit.Assert.*
import org.junit.Test

class AstrophysicsNumericalDomainTest {
    @Test fun habitableZoneHasConsistentTriStateAcrossFluxAndOrbit() {
        assertEquals("IN_HZ", Physics.habitableZoneOrbitStatus(5780.0, 1.0, 1.0))
        assertEquals("OUTSIDE_HZ", Physics.habitableZoneOrbitStatus(5780.0, 1.0, 0.1))
        assertEquals("UNKNOWN", Physics.habitableZoneOrbitStatus(5780.0, 1.0, 0.001))
        assertEquals("UNKNOWN", Physics.habitableZoneOrbitStatus(9000.0, 1.0, 1.0))
        assertEquals("UNKNOWN", Physics.habitableZoneOrbitStatus(null, 1.0, 1.0))
        assertFalse(Physics.isInHabitableZone(5780.0, 1.0, 0.001))

        val radius = 0.8
        val teff = 5780.0
        val flux = Physics.insolationEarthFlux(teff, 1.0, radius)
        assertEquals("IN_HZ", Physics.habitableZoneOrbitStatus(teff, 1.0, radius, optimistic = true))
        assertEquals("OUTSIDE_HZ", Physics.habitableZoneOrbitStatus(teff, 1.0, radius, optimistic = false))
        for (optimistic in listOf(true, false)) {
            assertEquals(Physics.habitableZoneFluxStatus(flux, teff, optimistic),
                Physics.habitableZoneOrbitStatus(teff, 1.0, radius, optimistic))
        }
        // Table 1 at the model solar reference temperature.
        val bounds = Physics.kopparapuHabitableZoneBoundsAu(teff, 1.0)
        assertEquals(1.776, 1 / (bounds.recentVenusAu * bounds.recentVenusAu), 1e-14)
        assertEquals(1.107, 1 / (bounds.runawayGreenhouseAu * bounds.runawayGreenhouseAu), 1e-14)
        assertEquals(0.356, 1 / (bounds.maxGreenhouseAu * bounds.maxGreenhouseAu), 1e-14)
        assertEquals(0.320, 1 / (bounds.earlyMarsAu * bounds.earlyMarsAu), 1e-14)
    }

    @Test fun equilibriumAndFourParameterSurfaceSimilarityStaySeparate() {
        assertEquals(254.6, Physics.equilibriumTempK(5772.0, 1.0, 1.0), 0.3)
        assertTrue(Physics.equilibriumTempK(5772.0, 1.0, 0.001).isNaN())
        assertEquals(1.0, Physics.computeSchulzeMakuchEsi(1.0, Physics.EARTH_DENSITY_GCM3,
            Physics.EARTH_ESCAPE_VEL_KMS, Physics.EARTH_SURFACE_TEMP_K), 1e-14)
        assertEquals(1.0f, Physics.radiusEquilibriumSimilarity(1.0, 255.0)!!, 0.0f)
    }

    @Test fun studentTHandlesExtremeCauchyTailAndSmallDistanceFromZero() {
        assertEquals(6.366197723675813e-201, Physics.studentTTwoTailedPValue(1e200, 1), 1e-215)
        assertEquals(0.9999999921202283, Physics.studentTTwoTailedPValue(1e-8, 20), 2e-15)
        assertEquals(0.0, Physics.studentTTwoTailedPValue(Double.POSITIVE_INFINITY, 20), 0.0)
        assertEquals(1.0, Physics.studentTTwoTailedPValue(0.0, 20), 0.0)
        assertTrue(Physics.studentTTwoTailedPValue(-1.0, 20).isNaN())
        assertTrue(Physics.studentTTwoTailedPValue(1.0, 0).isNaN())
    }

    @Test fun studentTAgreesWithIndependentSurvivalReferenceAcrossScales() {
        // Independent scipy.stats.t survival values (not computed by this implementation).
        val cases = listOf(
            Triple(3.3, 1, 0.18731554186375868), Triple(3.3, 2, 0.08084769380366799),
            Triple(3.3, 31, 0.0024369601312869784), Triple(150.0, 2, 4.4441481700943155e-5),
            Triple(10.0, 100001, 1.563301131947381e-23),
            Triple(0.01, Int.MAX_VALUE, 0.9920212873716656), Triple(1.0, Int.MAX_VALUE, 0.3173105079755903),
            Triple(8.0, Int.MAX_VALUE, 1.2441927265427332e-15)
        )
        for ((t, df, p) in cases) assertEquals("t=$t df=$df", p, Physics.studentTTwoTailedPValue(t, df), p * 1e-7)
    }
}
