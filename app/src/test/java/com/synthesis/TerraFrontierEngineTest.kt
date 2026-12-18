package com.synthesis

import com.synthesis.engine.terra.TerraFrontierEngine
import com.synthesis.engine.terra.TerraHydrostatic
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
    fun testReferenceHydrostaticAgainstGswPython() {
        // Independent GSW-Python 3.6.23: p_from_z(-depth, latitude), gauge dbar.
        for ((depth, latitude, expected) in listOf(
            Triple(0.0,0.0,0.0),
            Triple(1000.0,0.0,1007.9643846831358),
            Triple(5000.0,45.0,5100.902350627371),
            Triple(7000.0,0.0,7154.29380811417),
            Triple(7000.0,90.0,7192.789272003413),
            Triple(10_994.0,11.37,11_335.740342380215),
            Triple(11_500.0,-60.0,11_915.708962412124)
        )) {
            assertEquals(expected,TerraHydrostatic.seaPressureDbar(depth,latitude),1e-4)
        }
        assertEquals(1119.7505889346376,engine.computeHadalPressure(10994,11.37),1e-5)
        assertEquals(101325.0,TerraHydrostatic.absolutePressurePa(0.0,0.0),0.0)
        assertEquals(7_500.0,TerraHydrostatic.absolutePressurePa(0.0,90.0,7500.0),0.0)
        val gauge = TerraHydrostatic.seaPressureDbar(1000.0,0.0)
        assertEquals(1e4*gauge+101325,TerraHydrostatic.absolutePressurePa(1000.0,0.0),1e-8)
        assertTrue(TerraHydrostatic.seaPressureDbar(0.0,91.0).isNaN())
        assertTrue(TerraHydrostatic.seaPressureDbar(Double.POSITIVE_INFINITY,0.0).isNaN())
        assertTrue(engine.computeHadalPressure(-1).isNaN())
        assertTrue(engine.computeHadalPressure(11501).isNaN())
        assertTrue(TerraHydrostatic.absolutePressurePa(0.0,0.0,-1.0).isNaN())
    }

    @Test
    fun testMantleHydrationIsConditionalAndDoesNotInventFlux() {
        val scenario=engine.computeMantleHydrationBudget(1.5)
        assertEquals("Ringwoodit (γ-olivină) & Wadsleyit (β-fază)",scenario.mineralPhase)
        assertEquals(2.1e21,scenario.estimatedWaterMassKg,1e7)
        assertEquals(1.5,scenario.ratioToSurfaceOceans,1e-12)
        assertTrue(scenario.subductionWaterPumpRateMtYear.isNaN())
        assertTrue(engine.computeMantleHydrationBudget(-1.0).estimatedWaterMassKg.isNaN())
        assertTrue(engine.computeMantleHydrationBudget(Double.NaN).estimatedWaterMassKg.isNaN())
    }

    @Test
    fun testGeomagneticReferenceNeverProducesForecastOrRadiationRisk() {
        val source = engine.simulateGeomagneticDecayAndDrift(2025)
        assertFalse(source.isProjectionModel)
        assertEquals(36.0,source.northMagneticDriftKmPerYear,0.0)
        for (year in listOf(2026,2028,2076)) {
            val state=engine.simulateGeomagneticDecayAndDrift(year)
            assertFalse(state.isProjectionModel)
            assertTrue(state.currentIntensityMicroTesla.isNaN())
            assertTrue(state.northMagneticDriftKmPerYear.isNaN())
            assertTrue(state.intensityDecayRatePerDecadePercent.isNaN())
            assertTrue(state.lowEarthOrbitRadiationRisk.startsWith("Indisponibil"))
        }
    }

    @Test
    fun testReboundIsDisplacementScenarioNotRateOrExposedArea() {
        val half=engine.computeIsostaticRebound(0.5f)
        assertEquals(2160*917.0/3300*0.5,half.crustalReboundMeanMeters,1e-12)
        assertEquals(4200*917.0/3300*0.5,half.crustalReboundMaxMeters,1e-12)
        assertEquals(29.15,half.globalSeaLevelRiseMeters,1e-12)
        assertTrue(half.newExposedLandAreaKm2.isNaN())
        assertTrue(half.isSimplifiedLinearModel)
        assertEquals(0.0,engine.computeIsostaticRebound(0f).crustalReboundMeanMeters,0.0)
        assertTrue(engine.computeIsostaticRebound(Float.NaN).crustalReboundMeanMeters.isNaN())
        assertTrue(engine.computeIsostaticRebound(1.1f).crustalReboundMeanMeters.isNaN())
        assertEquals(-2671.0/29.0,engine.getPolarAltimetryState().annualIceMassBalanceGtYear,1e-12)
    }

    @Test
    fun testHadalTrenchesCatalogCompletenessAndProvenance() {
        // SYN-286: Validate provenance and domain [0..100], never enforce unverified per-trench >= 70%
        val trenches = engine.getHadalTrenchCatalog()
        assertTrue("Should contain at least 5 major hadal trenches", trenches.size >= 5)
        assertEquals(listOf(10935,10816,10106,9604,8378,7187), trenches.map { it.maxDepthMeters })
        val independentAbsoluteAtm = listOf(1113.6092508651793,1101.9226842558073,
            1028.799829522696,975.233348603209,849.1455124256735,726.3808861070972)
        trenches.zip(independentAbsoluteAtm).forEach { (row,expected) ->
            assertEquals(expected,row.pressureAtmospheres,1e-5)
        }
        assertEquals(6, trenches.first().depthUncertaintyMeters)
        assertTrue(trenches[4].name.contains("Brownson"))
        trenches.forEach { trench ->
            assertTrue("Depth must be hadal (> 6000m)", trench.maxDepthMeters > 6000)
            assertTrue("Provenance must cite GEBCO Seabed 2030", trench.mappingCoverageProvenance.contains("GEBCO"))
            val pct = trench.unmappedFloorPercent
            if (pct != null) {
                assertTrue("Measured unmapped percentage must be in [0, 100]", pct in 0.0..100.0)
            }
            assertTrue(trench.temperatureCelsius.isNaN())
            assertTrue(trench.depthReference.orEmpty().contains("doi.org"))
            assertTrue(trench.pressureAtmospheres.isFinite())
            assertTrue(trench.primaryEndemicOrganisms.all { it.contains("doi.org") })
        }
    }

    @Test
    fun testPublishedTerraBaselinesDoNotClaimProgressOrTelemetry() {
        val notes = engine.getFrontierProgressMetrics()
        assertEquals(1, notes.count { it.currentPercent.isFinite() })
        assertEquals(0.287f, notes.first().currentPercent, 1e-6f)
        assertTrue(notes.first().unitValue.contains("GEBCO_2026"))
        assertTrue(notes.any { it.targetLabel.contains("1,43 ± 0,27") })
        assertTrue(notes.any { it.targetLabel.contains("8,0 ± 0,9%") && it.currentPercent.isNaN() })
        assertTrue(notes.any { it.targetLabel.contains("22,071 µT") && it.targetLabel.contains("0 km; 2025,0") })
        val antarctic = engine.getPolarAltimetryState()
        assertTrue(antarctic.isHistoricalReference)
        assertEquals(26_920_000.0, antarctic.totalIceVolumeKm3, 0.0)
        assertEquals(58.3, antarctic.seaLevelEquivalentTotalMeters, 0.0)
        assertEquals(26_920_000.0, engine.computeIsostaticRebound(1f).iceVolumeLostKm3, 0.0)
    }

    @Test
    fun scopedAntarcticReferencesAndOverburdenDoNotClaimUnmeasuredValues() {
        val lakes = engine.getAntarcticSubglacialLakes().associateBy { it.id }
        val mercer = lakes.getValue("lake_mercer")
        assertEquals(1087.0, mercer.iceThicknessMeters!!, 0.0)
        assertEquals(15.0, mercer.estimatedWaterDepthMeters!!, 0.0)
        assertEquals(9_876_387.78035, mercer.pressureAtmospheres * 101325.0, 1e-4)
        val whillans = lakes.getValue("lake_whillans")
        assertEquals(2.2, whillans.estimatedWaterDepthMeters!!, 0.0)
        assertEquals(285.0, whillans.geothermalHeatFluxMwM2!!, 0.0)
        assertEquals(80.0, whillans.geothermalUncertaintyMwM2!!, 0.0)
        assertTrue(lakes.values.all { it.isolationAgeYears == "N/A" && !it.sourceReference.isNullOrBlank() })
        assertNull(lakes.getValue("lake_ellsworth").estimatedWaterDepthMeters)
        assertTrue(engine.getAntarcticBedrockFeatures().all { it.iceCoverThicknessMeters == null && it.isostaticReboundEstimateMeters == null })
        assertNull(engine.getPolarAltimetryState().radarPenetrationDepthMeters)
    }

    @Test
    fun testFrontierMysteriesContent() {
        val mysteries = engine.getFrontierMysteries()
        assertEquals(7, mysteries.size)
        mysteries.forEach { mystery ->
            assertTrue(mystery.misconception.isNotBlank())
            assertTrue(mystery.scientificDiscovery.isNotBlank())
            assertTrue(mystery.physicalPrinciple.isNotBlank())
        }
    }
}
