package com.synthesis

import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.ui.screens.RechartsDashboardHtmlBuilder
import com.synthesis.ui.screens.presentedArchiveRadius
import org.junit.Assert.*
import org.junit.Test

class ArchivePresentationTest {
    private val catalog = ExoplanetCandidate(
        toiId = "fixture",
        ticId = "TIC 1",
        disposition = TfopwgDisposition.PC,
        catalogSource = ExoplanetCatalogSource.TESS,
        orbitalPeriodDays = 18.0,
        transitDurationHours = null,
        transitDepthPpm = null,
        planetRadiusEarth = 2.44,
        planetMassEarth = null,
        insolationEarthFlux = null,
        equilibriumTempK = null,
        stellarTessMagnitude = null,
        stellarDistancePc = null,
        stellarEffTempK = null,
        stellarRadiusSun = null,
        createdDate = null,
        lastUpdated = null,
        worthInvestigatingScore = 0.99f,
        earthSimilarityIndex = 0.99f,
        isInHabitableZone = false,
        anomalyType = "NASA TESS Object of Interest (PC)",
        discoveryMethod = null
    )

    @Test fun physicalRadiusAndDerivedRadiusKeepSeparateLabels() {
        val reported = presentedArchiveRadius(catalog)
        assertFalse(reported.estimated)
        assertEquals("2.44 R⊕", reported.formattedValue)
        val modeled = presentedArchiveRadius(catalog.copy(radiusProvenance = "DERIVED_FROM_CATALOG_DEPTH"))
        assertTrue(modeled.estimated)
        assertEquals("~2.44 R⊕", modeled.formattedValue)
        val unknown = presentedArchiveRadius(catalog.copy(planetRadiusEarth = null, transitDepthPpm = 500.0))
        assertNull(unknown.valueEarth)
        assertEquals("N/A", unknown.formattedValue)
        val fallback = presentedArchiveRadius(catalog.copy(planetRadiusEarth = null, transitDepthPpm = 500.0, stellarRadiusSun = 1.0))
        assertTrue(fallback.estimated)
        assertEquals(2.439, requireNotNull(fallback.valueEarth), 0.01)
    }

    @Test fun fullFlagsAndAxisEligibilityAreIndependentOfBoundedChart() {
        val bundled = catalog.copy(toiId = "bundled", isLocalSnapshot = true,
            disposition = TfopwgDisposition.CONFIRMED, orbitalPeriodDays = 0.7)
        val confirmedWithoutPeriod = catalog.copy(toiId = "no period", disposition = TfopwgDisposition.CP,
            orbitalPeriodDays = null)
        val measuredMass = catalog.copy(toiId = "measured", planetRadiusEarth = null,
            planetMassEarth = 3.0, nasaMassProvenance = "Mass")
        val proxyMass = measuredMass.copy(toiId = "minimum", nasaMassProvenance = "Msini")
        val radiusRows = (0 until 1_000).map { catalog.copy(toiId = "fixture-$it") }
        val candidates = radiusRows + listOf(bundled, confirmedWithoutPeriod, measuredMass, proxyMass)
        val scope = RechartsDashboardHtmlBuilder.chartScope(candidates, limit = 14)
        assertEquals(1004, scope.inputRows)
        assertEquals(1002, scope.chartEligibleRows)
        assertEquals(1001, scope.radiusEligibleRows)
        assertEquals(1, scope.massEligibleRows)
        assertEquals(1, scope.bundledRows)
        assertEquals(2, scope.confirmedRows)
        assertEquals(1, scope.screeningRows)
        assertEquals(14, scope.chartSample.size)
        assertTrue(measuredMass in scope.chartSample)
        assertFalse(proxyMass in scope.chartSample)
        val flagged = RechartsDashboardHtmlBuilder.buildPlottableJsonArray(listOf(catalog, bundled))
        assertFalse(flagged.getJSONObject(0).getBoolean("hasScreeningFlag"))
        assertTrue(flagged.getJSONObject(1).getBoolean("hasScreeningFlag"))
        assertFalse(flagged.getJSONObject(0).has("score"))
        assertEquals(scope.chartSample, RechartsDashboardHtmlBuilder.chartScope(candidates, limit = 14).chartSample)
    }
}
