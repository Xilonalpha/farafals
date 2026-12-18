package com.synthesis

import com.synthesis.engine.exoplanet.SpaceWeatherMagnetosphereEngine
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnetosphereDimensionalReferenceTest {
    @Test fun windCompressionAndEnergyBudgetUseDistinctPhysicalMechanisms() {
        val engine = SpaceWeatherMagnetosphereEngine()
        fun model(density: Double, velocity: Double, xuv: Double) = engine.evaluateMagnetosphereAndShielding(
            "Earth reference", "Sun reference", 1.0, 1.0, 1.0,
            stellarWindVelocityKms = velocity, stellarWindDensityProtonsCm3 = density,
            stellarXuvFluxEarthUnits = xuv
        )
        val baseline = model(5.0, 400.0, 1.0)
        val compressedByDensity = model(320.0, 400.0, 1.0)
        val compressedByVelocity = model(5.0, 3200.0, 1.0)
        val noPhotons = model(5.0, 400.0, 0.0)
        assertEquals(1.338097536, baseline.solarWindRamPressureNanoPa, 1e-8)
        assertEquals(baseline.magnetopauseStandoffRadiusRp / 2.0, compressedByDensity.magnetopauseStandoffRadiusRp, 1e-10)
        assertEquals(compressedByDensity.magnetopauseStandoffRadiusRp, compressedByVelocity.magnetopauseStandoffRadiusRp, 1e-10)
        assertEquals(baseline.thermalXuvLossRateKgS, compressedByDensity.thermalXuvLossRateKgS, 0.0)
        assertEquals(baseline.thermalXuvLossRateKgS, compressedByVelocity.thermalXuvLossRateKgS, 0.0)
        assertEquals(0.0, noPhotons.thermalXuvLossRateKgS, 0.0)
        assertTrue(noPhotons.nonThermalIonLossRateKgS > 0.0)
        val earthRadiusM = 6.371e6 // independent reference, tolerate legacy radius convention
        val earthGM = 3.986004e14
        val energyBudget = 0.12 * Math.PI * earthRadiusM.pow(2) * 0.0045
        val escapePower = baseline.thermalXuvLossRateKgS * earthGM / earthRadiusM
        assertEquals(energyBudget, escapePower, 0.01 * energyBudget)
    }
}
