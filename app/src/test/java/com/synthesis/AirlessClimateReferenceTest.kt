package com.synthesis

import com.synthesis.domain.model.exoplanet.ClimateRegime
import com.synthesis.engine.exoplanet.EnergyBalanceClimateEngine
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AirlessClimateReferenceTest {
    @Test fun absorbedAndEmittedBlackbodyPowerAgreeWithoutInventedAtmosphereOrIce() {
        val engine = EnergyBalanceClimateEngine()
        val sigma = 5.670374419e-8
        val radius = 3.2e6
        for (insolation in listOf(0.1, 1.0, 3.0, 16.0)) {
            for (albedo in listOf(0.0, 0.3, 0.95, 1.0)) {
                val model = engine.simulateClimate("Vacuum reference", insolation, 0.0, 0.0, albedo)
                val absorbed = Math.PI * radius * radius * insolation * 1361.0 * (1.0 - albedo)
                val emitted = 4.0 * Math.PI * radius * radius * sigma * model.effectiveRadiativeTemperatureK!!.pow(4)
                assertEquals(absorbed, emitted, absorbed * 2e-14)
                assertEquals(ClimateRegime.AIRLESS_RADIATIVE_REFERENCE, model.climateRegime)
                assertEquals(0.0, model.greenhouseWarmingK, 0.0)
                assertTrue(model.meanSurfaceTempC.isNaN())
                assertTrue(model.runawayThresholdInsolation.isNaN())
                assertTrue(model.iceFreeSurfaceFractionPercent.isNaN())
                assertTrue(model.liquidOceanCoveragePercent.isNaN())
            }
        }
    }
}
