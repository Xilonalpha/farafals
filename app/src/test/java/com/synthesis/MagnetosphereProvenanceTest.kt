package com.synthesis

import com.synthesis.domain.model.exoplanet.ShieldingVerdict
import com.synthesis.engine.exoplanet.SpaceWeatherMagnetosphereEngine
import org.junit.Assert.*
import org.junit.Test

class MagnetosphereProvenanceTest {
    @Test fun assumptionsAndSevereOutputNeverAssertAtmosphericAbsence() {
        val engine = SpaceWeatherMagnetosphereEngine()
        fun evaluate(orbit: Double, density: Double = 1000.0, atmosphere: Double? = null) =
            engine.evaluateMagnetosphereAndShielding("scenario", "host", orbit, 1.0, 1.0,
                stellarWindDensityProtonsCm3 = density, initialAtmosphereMassKg = atmosphere)
        val nominal = evaluate(0.1)
        assertTrue(nominal.scenarioInputValues.contains("P_rot=24.0 h"))
        assertTrue(nominal.scenarioInputValues.contains("v_wind=450.0 km/s"))
        assertTrue(nominal.scenarioInputValues.contains("n_p=1000.0"))
        assertTrue(nominal.scenarioInputValues.contains("F_XUV=50.0"))
        assertEquals(nominal.atmosphericMassLossRateKgS, evaluate(1.0).atmosphericMassLossRateKgS, 0.0)
        val severe = evaluate(0.1, 1e10, 1e12)
        assertEquals(ShieldingVerdict.MODELED_SEVERE_EROSION_RISK, severe.shieldingVerdict)
        assertNull(severe.exteriorMagnetopauseRp)
        assertTrue(severe.spaceWeatherAnalysis.contains("indisponibilă"))
        assertNotNull(nominal.exteriorMagnetopauseRp)
        assertThrows(IllegalArgumentException::class.java) { evaluate(1.0, atmosphere = 6e24) }
        assertTrue(severe.interpretationLimit.contains("nu confirmă absența"))
        assertTrue(severe.modelAssumptionsNote.contains("1.0E12") && !severe.isEarthScaledAtmosphereScenario)
    }
}
