package com.synthesis

import com.synthesis.engine.exoplanet.BiosignatureTechnosignatureEngine
import com.synthesis.engine.exoplanet.EnergyBalanceClimateEngine
import com.synthesis.engine.exoplanet.climateCo2PartialPressureBar
import org.junit.Assert.*
import org.junit.Test

class AdvancedEvidenceBoundaryTest {
    @Test fun co2PartialPressureUsesMoleFractionAndTotalPressure() {
        assertEquals(0.00004,climateCo2PartialPressureBar(400.0,0.1),1e-14)
        assertEquals(0.004,climateCo2PartialPressureBar(400.0,10.0),1e-14)
        assertThrows(IllegalArgumentException::class.java) { climateCo2PartialPressureBar(1e6+1, 1.0) }
    }

    @Test fun assumedWaterDoesNotBecomePredictedOcean() {
        val result = EnergyBalanceClimateEngine().simulateClimate("fixture",1.0,0.0004,1.0,surfaceWaterFraction=0.7)
        assertTrue(result.liquidOceanCoveragePercent.isNaN())
        assertTrue(result.iceFreeSurfaceFractionPercent.isFinite())
    }

    @Test fun asymmetryNeverPopulatesLegacyArtificialProbability() {
        val result = BiosignatureTechnosignatureEngine().evaluateTechnosignatures("fixture","star",18.4,6.2,220000.0,null)
        assertEquals((18.4-6.2)/(18.4+6.2),result.transitAsymmetryIndex,1e-14)
        assertTrue(result.heuristicAnomalyIndex.isFinite())
        assertTrue(result.artificialMegastructureProbability.isNaN())
    }
}
