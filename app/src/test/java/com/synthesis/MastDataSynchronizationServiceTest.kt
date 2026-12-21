package com.synthesis

import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import com.synthesis.engine.xilon.XilonTransitDetector
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class MastDataSynchronizationServiceTest {

    private val astrometryEngine = AstrometryEngine()
    private val xilonDetector = XilonTransitDetector(astrometryEngine)

    private val sampleStar = MastStarProperties(
        ticId = "25155310",
        tMag = 10.72,
        teff = 5800.0,
        radiusSun = 1.27,
        massSun = 1.12,
        distancePc = 217.5,
        ra = 63.8569,
        dec = -69.2253,
        luminosity = 1.64
    )

    private val benchmarkMatch = ArchivalCrossMatch(
        status = ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION,
        canonicalName = "WASP-126 b",
        officialDisposition = "CONFIRMED",
        discoveryYear = 2016,
        discoveryFacility = "WASP-South",
        literaturePeriodDays = 3.2888,
        literatureDurationHours = 3.40,
        literatureDepthPpm = 6100.0,
        literatureRadiusEarth = 10.76,
        isBenchmarkTarget = true
    )

    @Test
    fun testXilonDetectorMeasuresRealTransitDepthFromPhotometry() {
        val points = (-60..60).map { i ->
            val phase = i * 0.005 // -0.30 to +0.30
            val inTransit = abs(phase) < 0.022
            val flux = if (inTransit) -0.0061 else ((i % 3 - 1) * 0.00015)
            MastPhotometryPoint(
                phase = phase,
                detrendedFlux = flux,
                modelFlux = if (inTransit) -0.0061 else 0.0
            )
        }

        val result = xilonDetector.analyzePhotometricTimeSeries(
            rawPoints = points,
            star = sampleStar,
            periodDays = 3.2888,
            sector = "Sector 1",
            tceName = "TCE_1",
            archivalMatch = benchmarkMatch,
            dvDurationHours = 3.40
        )

        assertEquals(points.size, result.photometricCadencesAnalyzed)
        assertTrue("Measured depth should be near 6100 ppm (got ${result.transitDepthPpm})", result.transitDepthPpm in 5000.0..7200.0)
        val radius = result.derivedPlanetRadiusEarth
        assertNotNull("Derived planet radius must not be null", radius)
        assertTrue("Derived planet radius should be ~10.8 R_Earth (got $radius)", radius!! in 9.0..12.5)
        assertTrue("SNR must exceed 7.1 (got ${result.signalToNoiseRatio})", result.signalToNoiseRatio >= 7.1)
    }

    @Test
    fun testXilonDetectorDistinguishesNoPhotometryFromFlatPhotometry() {
        val emptyResult = xilonDetector.analyzePhotometricTimeSeries(
            rawPoints = emptyList(),
            star = sampleStar,
            periodDays = 3.2888,
            sector = "Sector 1",
            tceName = "TCE_1",
            archivalMatch = benchmarkMatch
        )
        assertEquals(0, emptyResult.photometricCadencesAnalyzed)
        assertEquals("NO USABLE PHOTOMETRY", emptyResult.verdictTitle)

        // Flat photometry with no dip and no DV duration must report NO SIGNIFICANT TRANSIT + actual point count
        val flatPoints = (-40..40).map { i ->
            MastPhotometryPoint(
                phase = i * 0.01,
                detrendedFlux = ((i % 5 - 2) * 0.00005),
                modelFlux = null
            )
        }
        val flatResult = xilonDetector.analyzePhotometricTimeSeries(
            rawPoints = flatPoints,
            star = sampleStar,
            periodDays = 3.2888,
            sector = "Sector 1",
            tceName = "TCE_1",
            archivalMatch = benchmarkMatch,
            dvDurationHours = null
        )
        assertEquals(flatPoints.size, flatResult.photometricCadencesAnalyzed)
        assertEquals("PHOTOMETRY INCONCLUSIVE", flatResult.verdictTitle)
    }

    @Test
    fun testCheopsAndBenchmarkMetadataHonesty() {
        val finder = ExoplanetCandidateFinder()
        val cheops = finder.getCheopsAndGaiaCatalog()
        val wasp103 = cheops.first { it.toiId == "WASP-103 b" }
        val wasp189 = cheops.first { it.toiId == "WASP-189 b" }
        assertEquals(2014, wasp103.discoveryYear)
        assertEquals(2018, wasp189.discoveryYear)

        val phl = finder.getPhlHabitableCatalog()
        val toi700d = phl.first { it.toiId == "TOI-700 d" }
        val kepler1649c = phl.first { it.toiId == "Kepler-1649 c" }
        val kepler452b = phl.first { it.toiId == "Kepler-452 b" }
        assertNull("TOI-700 d has no measured RV/TTV mass", toi700d.planetMassEarth)
        assertNull("Kepler-1649 c has no measured mass", kepler1649c.planetMassEarth)
        assertNull("Kepler-452 b has no measured mass", kepler452b.planetMassEarth)
    }
}
