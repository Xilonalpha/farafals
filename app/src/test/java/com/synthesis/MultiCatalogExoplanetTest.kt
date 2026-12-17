package com.synthesis

import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class MultiCatalogExoplanetTest {

    private lateinit var finder: ExoplanetCandidateFinder

    @Before
    fun setUp() {
        finder = ExoplanetCandidateFinder()
    }

    @Test
    fun testPhlHabitableCatalogContainsGoldStandardPlanets() {
        val phlPlanets = finder.getPhlHabitableCatalog()
        assertTrue("PHL catalog should have at least 8 top habitable candidates", phlPlanets.size >= 8)

        // Check Teegarden's Star b (highest ESI, dynamically computed at 255 K reference per SYN-047)
        val teegarden = phlPlanets.firstOrNull { it.toiId.contains("Teegarden") }
        assertNotNull("Teegarden's Star b must be present", teegarden)
        val teegardenExpectedEsi = finder.calculateEarthSimilarityIndex(teegarden!!.planetRadiusEarth, teegarden.equilibriumTempK)!!
        assertEquals(teegardenExpectedEsi, teegarden.earthSimilarityIndex ?: 0f, 1e-4f)
        assertTrue("Teegarden's Star b ESI should be >= 0.90", teegarden.earthSimilarityIndex!! >= 0.90f)
        assertEquals(ExoplanetCatalogSource.PHL_HABITABLE, teegarden.catalogSource)
        assertTrue(teegarden.isInHabitableZone)

        // Check TOI-700 d (TESS prime discovery)
        val toi700d = phlPlanets.firstOrNull { it.toiId == "TOI-700 d" }
        assertNotNull("TOI-700 d must be present", toi700d)
        val toi700ExpectedEsi = finder.calculateEarthSimilarityIndex(toi700d!!.planetRadiusEarth, toi700d.equilibriumTempK)!!
        assertEquals(toi700ExpectedEsi, toi700d.earthSimilarityIndex ?: 0f, 1e-4f)
        assertTrue("TOI-700 d ESI should be >= 0.90", toi700d.earthSimilarityIndex!! >= 0.90f)

        // Check Proxima Centauri b
        val proxima = phlPlanets.firstOrNull { it.toiId.contains("Proxima Centauri b") }
        assertNotNull("Proxima Centauri b must be present", proxima)
        val proximaExpectedEsi = finder.calculateEarthSimilarityIndex(proxima!!.planetRadiusEarth, proxima.equilibriumTempK)!!
        assertEquals(proximaExpectedEsi, proxima.earthSimilarityIndex ?: 0f, 1e-4f)

        // Check TRAPPIST-1 e
        val trappist = phlPlanets.firstOrNull { it.toiId.contains("TRAPPIST-1 e") }
        assertNotNull("TRAPPIST-1 e must be present", trappist)
        val trappistExpectedEsi = finder.calculateEarthSimilarityIndex(trappist!!.planetRadiusEarth, trappist.equilibriumTempK)!!
        assertEquals(trappistExpectedEsi, trappist.earthSimilarityIndex ?: 0f, 1e-4f)

        // Check LHS 1140 b
        val lhs1140 = phlPlanets.firstOrNull { it.toiId.contains("LHS 1140 b") }
        assertNotNull("LHS 1140 b must be present", lhs1140)
    }

    @Test
    fun testCheopsAndGaiaCatalog() {
        val cheopsPlanets = finder.getCheopsAndGaiaCatalog()
        assertTrue("CHEOPS & Gaia catalog should contain key European mission targets", cheopsPlanets.size >= 5)

        val nu2Lupi = cheopsPlanets.firstOrNull { it.toiId.contains("Nu2 Lupi d") }
        assertNotNull("Nu2 Lupi d must be present", nu2Lupi)
        assertEquals(ExoplanetCatalogSource.CHEOPS_GAIA, nu2Lupi!!.catalogSource)

        val ltt9779 = cheopsPlanets.firstOrNull { it.toiId.contains("LTT 9779 b") }
        assertNotNull("LTT 9779 b must be present", ltt9779)
        assertEquals("Neptunian Desert Anomaly", ltt9779!!.anomalyType)

        val wasp103 = cheopsPlanets.firstOrNull { it.toiId.contains("WASP-103 b") }
        assertNotNull("WASP-103 b must be present", wasp103)
        assertEquals("Ultra-Short Period Hot Jupiter (USP)", wasp103!!.anomalyType)
    }
}
