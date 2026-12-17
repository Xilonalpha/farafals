package com.synthesis

import com.synthesis.domain.model.exoplanet.MastBatchJob
import com.synthesis.domain.model.exoplanet.MastBatchJobStatus
import com.synthesis.domain.model.exoplanet.MastBatchQueueSummary
import com.synthesis.domain.model.exoplanet.PhotometricDataPoint
import com.synthesis.service.StellarTemplateLibraryService
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MastBatchProcessingEngineTest {

    private val templateService = StellarTemplateLibraryService()

    @Test
    fun testStellarTemplateLibraryProvidesAstrophysicalTemplates() {
        val templates = templateService.getAllTemplates()
        assertEquals("Template library should include 8 astrophysical classes", 8, templates.size)
        assertTrue("All templates must have non-empty names and formulas", templates.all {
            it.name.isNotBlank() && it.formulaDescription.isNotBlank() && it.sampleCurve.isNotEmpty()
        })
        val transitTemplate = templates.first { it.id.contains("transit", ignoreCase = true) || it.name.contains("Tranzit", ignoreCase = true) }
        assertTrue(
            "Transit template diagnostics must include Keplerian P^(1/3)*R*M^(-1/3) scaling",
            transitTemplate.diagnosticVerificationFeatures.any { it.contains("1/3") }
        )
    }

    @Test
    fun testStellarTemplateMatchingRanksSyntheticBoxTransitAndRejectsFlatNull() {
        // SYN-284: Explicitly named synthetic box-transit fixture; verify class identification AND flat null rejection
        val periodDays = 3.5
        val points = (0 until 60).map { i ->
            val minute = i * 5.0
            val bjd = 2460500.0 + (minute / 1440.0)
            val inTransit = i in 24..36
            val flux = if (inTransit) 0.988 else 1.000
            PhotometricDataPoint(
                minuteOffset = minute,
                bjdTime = bjd,
                relativeFlux = flux,
                fluxError = 0.0008
            )
        }

        val matches = templateService.matchObservedLightCurve(
            points = points,
            periodDays = periodDays,
            durationHours = 1.0
        )
        assertTrue("Template matching must return ranked scores", matches.isNotEmpty())
        val top = matches.first()
        assertTrue("Confidence must be in [0, 100]", top.confidencePercent in 0.0..100.0)
        assertNotNull("Best template must be populated", top.template)
        // Top match for a symmetric box-shaped dip must be a transit or eclipsing class (not a positive flare)
        assertFalse(
            "Symmetric box dip must not be classified as a positive stellar flare (got ${top.template!!.id})",
            top.template!!.id.contains("flare", ignoreCase = true)
        )
        for (i in 0 until matches.size - 1) {
            assertTrue(matches[i].confidencePercent >= matches[i + 1].confidencePercent - 1e-6)
        }

        // Flat null curve must yield zero best matches across all templates
        val flatNull = (0 until 60).map { i ->
            PhotometricDataPoint(minuteOffset = i * 5.0, bjdTime = 2460500.0 + (i * 5.0 / 1440.0), relativeFlux = 1.0, fluxError = 0.001)
        }
        val flatMatches = templateService.matchObservedLightCurve(flatNull, periodDays = periodDays, durationHours = 1.0)
        assertTrue("Flat null model must still return evaluated templates", flatMatches.isNotEmpty())
        assertTrue("Flat null curve must mark NO template as best match", flatMatches.none { it.isBestMatch })
    }

    @Test
    fun testMastBatchModelsAndQueueSummaryInvariants() {
        val jobs = listOf(
            MastBatchJob(
                id = "j1",
                targetName = "TIC 384159646",
                mission = "TESS",
                status = MastBatchJobStatus.COMPLETED,
                isCandidateDiscovered = true
            ),
            MastBatchJob(
                id = "j2",
                targetName = "TOI-700",
                mission = "TESS",
                status = MastBatchJobStatus.QUEUED
            )
        )
        val summary = MastBatchQueueSummary(
            totalJobs = jobs.size,
            completedCount = jobs.count { it.status == MastBatchJobStatus.COMPLETED },
            queuedCount = jobs.count { it.status == MastBatchJobStatus.QUEUED },
            candidatesDiscoveredCount = jobs.count { it.isCandidateDiscovered }
        )

        assertEquals(2, summary.totalJobs)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.queuedCount)
        assertEquals(1, summary.candidatesDiscoveredCount)
        assertEquals(0, abs(summary.completedCount + summary.queuedCount - summary.totalJobs))
    }
}
