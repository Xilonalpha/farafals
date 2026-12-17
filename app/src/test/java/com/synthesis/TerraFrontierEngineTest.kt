package com.synthesis

import com.synthesis.engine.terra.TerraFrontierEngine
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class TerraFrontierEngineTest {

    private lateinit var engine: TerraFrontierEngine

    @Before
    fun setUp() {
        engine = TerraFrontierEngine()
    }

    @Test
    fun testHadalPressureAtChallengerDeep() {
        val pressureAtm = engine.computeHadalPressure(10994)
        // Challenger deep is around 1080 - 1100 atmospheres
        assertTrue("Pressure should be extreme (> 1000 atm)", pressureAtm > 1000.0)
        assertTrue("Pressure should be physically realistic (< 1200 atm)", pressureAtm < 1200.0)
    }

    @Test
    fun testMantleHydrationBudgetExceedsSurfaceOceans() {
        val defaultMantleWater = engine.computeMantleHydrationBudget(1.5)
        assertEquals("Ringwoodit (γ-olivină) & Wadsleyit (β-fază)", defaultMantleWater.mineralPhase)
        assertTrue("Mantle water mass should exceed 1e21 kg", defaultMantleWater.estimatedWaterMassKg > 1e21)
        assertTrue("Mantle water should be at least 1.4x all surface oceans combined", defaultMantleWater.ratioToSurfaceOceans >= 1.4)
    }

    @Test
    fun testGeomagneticDecayAndPolarDriftModelRegression() {
        // SYN-287: Explicit simulation/projection model regression test (not a validated forecast)
        val state2026 = engine.simulateGeomagneticDecayAndDrift(2026)
        val state2028 = engine.simulateGeomagneticDecayAndDrift(2028)
        assertTrue("Geomagnetic output must be explicitly marked as a projection model", state2026.isProjectionModel)
        assertEquals(22.4, state2026.currentIntensityMicroTesla, 0.1)
        assertEquals(35.0, state2026.northMagneticDriftKmPerYear, 0.5)
        assertTrue("WMM2025/IGRF-14 model drift should decelerate post-2026", state2028.northMagneticDriftKmPerYear < state2026.northMagneticDriftKmPerYear)
        assertTrue(state2026.isSplittingIntoDoubleCore)
    }

    @Test
    fun testHadalTrenchesCatalogCompletenessAndProvenance() {
        // SYN-286: Validate provenance and domain [0..100], never enforce unverified per-trench >= 70%
        val trenches = engine.getHadalTrenchCatalog()
        assertTrue("Should contain at least 5 major hadal trenches", trenches.size >= 5)
        trenches.forEach { trench ->
            assertTrue("Depth must be hadal (> 6000m)", trench.maxDepthMeters > 6000)
            assertTrue("Provenance must cite GEBCO Seabed 2030", trench.mappingCoverageProvenance.contains("GEBCO"))
            val pct = trench.unmappedFloorPercent
            if (pct != null) {
                assertTrue("Measured unmapped percentage must be in [0, 100]", pct in 0.0..100.0)
            }
            assertFalse(trench.primaryEndemicOrganisms.isEmpty())
        }
    }

    @Test
    fun testFrontierMysteriesContent() {
        val mysteries = engine.getFrontierMysteries()
        assertEquals(7, mysteries.size)
        mysteries.forEach { mystery ->
            assertTrue(mystery.misconception.isNotBlank())
            assertTrue(mystery.scientificDiscovery.isNotBlank())
            assertTrue(mystery.physicalPrinciple.isNotBlank())
            assertTrue(mystery.explorationReadinessPercent in 0..100)
        }
    }
}
