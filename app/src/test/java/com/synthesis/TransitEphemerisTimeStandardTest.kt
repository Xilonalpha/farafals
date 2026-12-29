package com.synthesis

import com.synthesis.engine.exoplanet.RealTransitPlannerEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitEphemerisTimeStandardTest {
    @Test
    fun acceptsOnlyExplicitNasaBarycentricDynamicalTime() {
        assertTrue(RealTransitPlannerEngine.hasExplicitBjdTdbScale("BJD-TDB"))
        for (incompatible in listOf(null, "", "BJD", "JD", "HJD", "HJD-TDB", "HJD-UTC", "BJD-TT", "BJD-UTC")) {
            assertFalse(RealTransitPlannerEngine.hasExplicitBjdTdbScale(incompatible))
        }
    }

    @Test
    fun rejectsMissingOrIncoherentCompositeReferences() {
        assertTrue(RealTransitPlannerEngine.hasMatchedEpochPeriodReferences("Rice et al. 2022", "Rice et al. 2022"))
        assertFalse(RealTransitPlannerEngine.hasMatchedEpochPeriodReferences("Borsato et al. 2021", "Stassun et al. 2017"))
        assertFalse(RealTransitPlannerEngine.hasMatchedEpochPeriodReferences(null, null))
        assertFalse(RealTransitPlannerEngine.hasMatchedEpochPeriodReferences(" ", " "))
    }
}
