package com.synthesis

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.K2CandidateDto
import com.synthesis.data.remote.dto.KeplerKoiDto
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import org.junit.Assert.*
import org.junit.Test

class ExoplanetCandidateClassificationTest {
    private val finder = ExoplanetCandidateFinder()

    @Test fun k2ConvertsPercentExactlyAndDoesNotInventPlanetFromEpicHost() {
        val input = K2CandidateDto(epicCandName = "EPIC 201912552.01", epicName = "EPIC 201912552",
            k2cDisp = "CANDIDATE", plTranDep = 0.113, plTranDur = 0.125, plOrbPer = 32.9)
        val row = finder.rankK2Candidates(listOf(input)).single()
        assertEquals(1130.0, row.transitDepthPpm!!, 1e-10)
        assertEquals(3.0, row.transitDurationHours!!, 0.0)
        assertEquals("K2:EPIC 201912552.01", row.archiveObjectKey)
        assertEquals("EPIC 201912552", row.starName)
        assertEquals("", row.ticId)
        assertTrue(finder.rankK2Candidates(listOf(input.copy(epicCandName = null))).isEmpty())
        assertTrue(finder.rankK2Candidates(listOf(input.copy(epicName = "EPIC 201912553"))).isEmpty())
        assertNull(finder.rankK2Candidates(listOf(input.copy(plTranDep = Double.POSITIVE_INFINITY))).single().transitDepthPpm)
    }

    @Test fun koiHostNeverBecomesTicAndPipelineCannotConfirmMissingArchiveDisposition() {
        val input = KeplerKoiDto(kepoiName = "K00001.02", kepId = 11446443, koiPdisposition = "CONFIRMED",
            koiPeriod = Double.NaN, koiPrad = -1.0, koiDepth = -1.0, koiSteff = 5760.0)
        val row = finder.rankKeplerCandidates(listOf(input)).single()
        assertEquals("KIC 11446443", row.kicId)
        assertEquals("", row.ticId)
        assertEquals(TfopwgDisposition.UNKNOWN, row.disposition)
        assertNull(row.orbitalPeriodDays)
        assertNull(row.planetRadiusEarth)
        assertNull(row.transitDepthPpm)
        assertEquals("UNKNOWN", row.hzStatus)
        assertTrue(finder.rankKeplerCandidates(listOf(input.copy(koiDisposition = "FALSE ALARM"))).isEmpty())
    }

    @Test fun toiComponentsKeepTheirOwnIdentityAndPpmOnSharedHost() {
        val input = TessObjectOfInterestDto(toi = 2404.01, tid = 51331458, tfopwgDisp = "PC",
            plOrbPer = 0.9, plRadE = 2.0, plTranDep = 100.0)
        val sibling = input.copy(toi = 2404.02)
        val rows = finder.rankCandidates(listOf(input, sibling))
        assertEquals(setOf("TOI:TOI-2404.01", "TOI:TOI-2404.02"), rows.map { it.archiveObjectKey }.toSet())
        rows.forEach {
            assertEquals("TIC 51331458", it.ticId)
            assertEquals(100.0, it.transitDepthPpm!!, 0.0)
            assertNull(it.anomalyType)
            assertNull(it.planetMassEarth)
            assertTrue(it.scoreReasoning.any { note -> note.startsWith("Ultra-short") })
        }
        assertTrue(finder.rankCandidates(listOf(input.copy(tid = null), input.copy(toi = Double.NaN))).isEmpty())
    }

    @Test fun confirmedAstrobiologyUsesArchiveIdentityAndKeepsModeledValuesSeparate() {
        val response = requireNotNull(javaClass.getResource("/candidate_finder/nasa-ps-sample.json")).readText()
        val dtos = com.google.gson.Gson().fromJson(response, Array<ConfirmedExoplanetDto>::class.java).toList()
        val byName = finder.transformConfirmedPlanets(dtos).associateBy { it.toiId }
        val row = byName.getValue("TOI-1338 c")
        assertEquals("TIC 260128333", row.ticId)
        assertEquals("TOI-1338 A", row.starName)
        assertEquals("PS:toi-1338 c", row.archiveObjectKey)
        assertNotEquals(row.archiveObjectKey, byName.getValue("TOI-1338 b").archiveObjectKey)
        assertEquals("NASA_CALCULATED", row.radiusProvenance)
        assertEquals("UNKNOWN", row.hzStatus)
        assertNull(row.earthSimilarityIndex)
        assertNull(row.anomalyType)
        val candidate = dtos.single { it.plName == "TOI-1338 c" }.copy(plBmassProv = "Msini")
        assertNull(finder.transformConfirmedPlanets(listOf(candidate)).single().planetMassEarth)
        val wasp = byName.getValue("WASP-126 b")
        assertEquals(7005.7248, wasp.transitDepthPpm!!, 1e-8)
        val imaged = byName.getValue("HIP 65426 b")
        assertNull(imaged.equilibriumTempK)
        assertNotNull(imaged.effectiveTempK)
    }

    @Test fun catalogInputsDoNotEstablishRareAnomalyOrComposition() {
        assertNull(finder.detectAstrophysicalAnomaly(2.0, 3.5, null, 1300.0, false))
        assertNull(finder.detectAstrophysicalAnomaly(390.0, 2.0, null, 255.0, true))
        assertTrue(finder.detectAstrophysicalAnomaly(0.9, null, null, null, false)!!.contains("undetermined"))
        assertNull(finder.detectAstrophysicalAnomaly(Double.NaN, 1.0, 1.0, 280.0, true))
    }
}
