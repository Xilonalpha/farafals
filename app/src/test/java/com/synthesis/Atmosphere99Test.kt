package com.synthesis

import com.synthesis.domain.model.exoplanet.*
import com.synthesis.engine.exoplanet.BiosignatureTechnosignatureEngine
import com.synthesis.engine.physics.AstrophysicsConstants
import org.junit.Assert.*
import org.junit.Test

class Atmosphere99Test {
    private val engine = BiosignatureTechnosignatureEngine()
    private fun gas(id: String, ppm: Double, sigma: Double = 4.0) =
        AtmosphericMolecule(id, id, ppm, sigma, false, false)
    private fun assess(vararg gases: AtmosphericMolecule) =
        engine.evaluateBiosignatures("test", "test", 295.0, gases.toList())

    @Test fun noFalseZeroOrProxy() {
        assertTrue(assess().biosignatureScore.isNaN())
        val methane = gas("CH4", 2.0)
        val water = gas("H2O", 500.0)
        val carbon = gas("CO2", 400.0)
        val oxygen = gas("O2", 200000.0)
        assertTrue(assess(methane, water, carbon, oxygen).thermodynamicDisequilibriumMetric.isFinite())
        for (x in listOf(gas("O3", 1.0), gas("O2", 100.0, 2.9))) {
            val result = assess(methane, water, carbon, x)
            assertFalse(result.isThermodynamicEnergyFromO3Proxy)
            assertTrue(result.thermodynamicDisequilibriumMetric.isNaN())
        }
        assertTrue(assess(methane, gas(" ch4 ",1.0)).biosignatureScore.isNaN())
        assertTrue(assess(oxygen, gas("N2", 900000.0)).biosignatureScore.isNaN())
    }

    @Test fun fluxAndUncertaintyEdges() {
        for (flux in listOf(0.320, 1.776)) {
            assertEquals("IN_HZ", AstrophysicsConstants.habitableZoneFluxStatus(flux,5780.0))
        }
        assertEquals("UNKNOWN", AstrophysicsConstants.habitableZoneFluxStatus(1.0, 2599.0))
        val u = PhysicalUncertaintyQuantification(1.0,1e-8,1.0,0.0,250.0,1.0,8.0,1e-9,90.0,0.1,Double.NaN,4)
        assertTrue(u.formatPeriodWithSigma().contains("e-09"))
        assertTrue(u.formatLatexString().contains("10^{-8}"))
        assertEquals("SUB-PRAG", tsmScreeningTier(1.2,10.0))
        assertTrue(tsmScreeningTier(1.2,10.1).startsWith("TIER 1"))
    }
}
