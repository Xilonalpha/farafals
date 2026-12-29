package com.synthesis

import com.synthesis.domain.model.exoplanet.TessSurveyCriteria
import com.synthesis.domain.model.exoplanet.TessSurveyDiscovery
import com.synthesis.domain.model.exoplanet.TessSurveyScoutStatus
import org.junit.Assert.*
import org.junit.Test

class TessSurveyWorkManagerTest {

    @Test
    fun testTessSurveyCriteriaDefaultsAndCustomization() {
        val defaultCriteria = TessSurveyCriteria()
        assertEquals(12.0, defaultCriteria.maxTmag, 0.001)
        assertEquals(7.1, defaultCriteria.minSnr, 0.001)
        assertEquals(400.0, defaultCriteria.minDepthPpm, 0.001)
        assertTrue(defaultCriteria.dwarfStarsOnly)
        assertTrue(defaultCriteria.unvettedNonToiPreferred)
        assertEquals(6, defaultCriteria.scanBatchSize)

        val customCriteria = defaultCriteria.copy(
            maxTmag = 10.5,
            minSnr = 10.0,
            minDepthPpm = 800.0,
            dwarfStarsOnly = false,
            scanBatchSize = 12
        )
        assertEquals(10.5, customCriteria.maxTmag, 0.001)
        assertEquals(10.0, customCriteria.minSnr, 0.001)
        assertEquals(800.0, customCriteria.minDepthPpm, 0.001)
        assertFalse(customCriteria.dwarfStarsOnly)
        assertEquals(12, customCriteria.scanBatchSize)
    }

    @Test
    fun newSurveyRequestUsesFrozenCriteriaAndDoesNotReadLegacyMutablePreferences() {
        val frozen = TessSurveyCriteria(maxTmag = 11.5, minSnr = 8.0, scanBatchSize = 12)
        val newer = frozen.copy(maxTmag = 10.1, minSnr = 9.0, scanBatchSize = 4)
        val input = com.synthesis.service.worker.surveyWorkCriteriaData(frozen)
        assertEquals(frozen, com.synthesis.service.worker.surveyWorkCriteria(input) {
            fail("A request with an immutable snapshot must not load mutable preferences.")
            newer
        })
        assertEquals(newer, com.synthesis.service.worker.surveyWorkCriteria(androidx.work.Data.EMPTY) { newer })
    }

    @Test
    fun testTessSurveyScoutStatusFormatting() {
        val now = System.currentTimeMillis()

        val justNowStatus = TessSurveyScoutStatus(
            isPeriodicEnabled = true,
            lastRunTimestampMs = now - 15_000L, // 15s ago
            lastRunStatus = "SUCCESS",
            totalStarsEvaluated = 18,
            discoveriesCount = 2,
            lastDiscoveredTic = "384159646"
        )
        assertEquals("Chiar acum", justNowStatus.formattedLastRun)

        val minutesAgoStatus = TessSurveyScoutStatus(
            isPeriodicEnabled = true,
            lastRunTimestampMs = now - (25 * 60 * 1000L), // 25 min ago
            lastRunStatus = "SUCCESS",
            totalStarsEvaluated = 36,
            discoveriesCount = 4,
            lastDiscoveredTic = "268301217"
        )
        assertEquals("25m în urmă", minutesAgoStatus.formattedLastRun)

        val scheduledStatus = TessSurveyScoutStatus(
            isPeriodicEnabled = true,
            lastRunTimestampMs = 0L,
            lastRunStatus = "STANDBY (Programat)",
            totalStarsEvaluated = 0,
            discoveriesCount = 0,
            lastDiscoveredTic = null
        )
        assertEquals("Programat (Așteptare ciclu)", scheduledStatus.formattedLastRun)
    }

    @Test
    fun testTessSurveyDiscoveryCreationAndIntegrity() {
        val discovery = TessSurveyDiscovery(
            ticId = "384159646",
            starName = "TOI-1895.01",
            depthPpm = 4850.0,
            depthMagnitudeDelta = 0.0053,
            orbitalPeriodDays = 748.07,
            derivedRadiusEarth = 10.5,
            snr = 21.4,
            hostStarTmag = 9.75,
            hostStarRadiusSun = 0.98,
            transitDurationHours = 14.8,
            verdictLabel = "AUTONOMOUS EXOPLANET CANDIDATE",
            scientificRationale = "Semnal fotometric robust validat."
        )

        assertEquals("384159646", discovery.ticId)
        assertEquals(4850.0, discovery.depthPpm, 0.01)
        assertEquals(21.4, discovery.snr, 0.01)
        assertTrue(discovery.derivedRadiusEarth > 0)
        assertTrue(discovery.timestampMs > 0)
    }

    @Test
    fun testSurveyRepositoryFilteringAndCandidateDeduplication() = kotlinx.coroutines.runBlocking {
        // SYN-230 / SYN-232 / SYN-234 / SYN-289: Exercise real TessArchiveSurveyRepository with controlled stub API
        val sampleToiDwarf = com.synthesis.data.remote.dto.TessObjectOfInterestDto(
            toi = 700.01, archiveToiKey = "700.01",
            tid = 150428135L,
            tfopwgDisp = "PC",
            plOrbPer = 9.977,
            plTranDurH = 2.2,
            plTranDep = 620.0,
            plRadE = 1.19,
            stTmag = 10.9,
            stRad = 0.42,
            stTeff = 3480.0
        )
        val sampleToiGiant = com.synthesis.data.remote.dto.TessObjectOfInterestDto(
            toi = 9999.01, archiveToiKey = "9999.01",
            tid = 99990001L,
            tfopwgDisp = "PC",
            plOrbPer = 4.2,
            plTranDurH = 3.5,
            plTranDep = 2500.0,
            plRadE = 5.0,
            stTmag = 9.5,
            stRad = 2.4, // Evolved giant (>1.3 R_sun) must be excluded when dwarfStarsOnly=true
            stTeff = 6800.0
        )
        val invalidDepthToi = com.synthesis.data.remote.dto.TessObjectOfInterestDto(
            toi = 8888.01, archiveToiKey = "8888.01",
            tid = 88880001L,
            tfopwgDisp = "PC",
            plOrbPer = 2.0,
            plTranDurH = 1.5,
            plTranDep = 1_200_000.0, // >= 1e6 ppm depth: physically impossible (SYN-232)
            plRadE = 10.0,
            stTmag = 10.0,
            stRad = 0.8,
            stTeff = 5000.0
        )

        val stubApi = java.lang.reflect.Proxy.newProxyInstance(
            com.synthesis.data.remote.api.ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(com.synthesis.data.remote.api.ExoplanetArchiveApi::class.java)
        ) { _, method, _ ->
            if (method.name == "queryToiTable") listOf(sampleToiDwarf, sampleToiDwarf, invalidDepthToi, sampleToiGiant)
            else emptyList<Any>()
        } as com.synthesis.data.remote.api.ExoplanetArchiveApi

        val repo = com.synthesis.data.repository.exoplanet.TessArchiveSurveyRepository(stubApi)
        val criteria = TessSurveyCriteria(
            maxTmag = 12.0,
            minSnr = 1.0,
            minDepthPpm = 400.0,
            dwarfStarsOnly = true,
            unvettedNonToiPreferred = true,
            scanBatchSize = 6
        )

        val firstScan = repo.executeArchiveSurveyScan(criteria)
        assertEquals("Duplicate TOI + evolved giant + invalid >=1e6 ppm depth must leave 1 newly seen dwarf candidate", 1, firstScan.newlyDiscoveredCount)
        assertEquals("150428135", firstScan.discoveries.first().ticId)
        assertNotNull("unvettedNonToiPreferred must report explicit TOI-only scope note (SYN-230)", firstScan.criteriaLimitationNote)
        assertTrue("Catalog radius provenance must be documented in rationale (SYN-233)", firstScan.discoveries.first().scientificRationale.contains("pl_rade", ignoreCase = true))

        // Second scan on identical API response must NOT increment newlyDiscoveredCount (SYN-234)
        val secondScan = repo.executeArchiveSurveyScan(criteria)
        assertEquals("Repeating scan on identical TOI rows must report 0 newly discovered candidates", 0, secondScan.newlyDiscoveredCount)
    }
}
