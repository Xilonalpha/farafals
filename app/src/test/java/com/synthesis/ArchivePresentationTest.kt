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

    @Test fun dashboardHtmlDeclaresAnOfflineOnlyContentPolicy() {
        val html = RechartsDashboardHtmlBuilder.buildHtml(listOf(catalog))
        assertTrue(html.contains("http-equiv=\"Content-Security-Policy\""))
        assertTrue(html.contains("default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'"))
        assertTrue(html.contains("base-uri 'none'; form-action 'none'"))
        assertFalse(Regex("<script[^>]+src=", RegexOption.IGNORE_CASE).containsMatchIn(html))
        assertTrue(html.contains("<script>"))
        assertTrue(html.contains("fixture"))
    }

    @Test fun archiveChartDoesNotPresentCacheOrUnknownAsLive() {
        val rows = listOf(catalog.copy(isLocalSnapshot = true, isBundledArchiveRecord = true),
            catalog.copy(isLocalSnapshot = true, archiveRetrievedAtMillis = 1234),
            catalog.copy(archiveRetrievedAtMillis = 1234),
            catalog.copy(archiveRetrievedAtMillis = 0), catalog.copy(isLocalSnapshot = true))
        val scope = RechartsDashboardHtmlBuilder.chartScope(rows)
        assertEquals(1, scope.bundledRows)
        assertEquals(listOf(1, 1, 1, 2), RechartsDashboardHtmlBuilder.ArchiveOrigin.entries.map { scope.originCounts[it] })
        val data = RechartsDashboardHtmlBuilder.buildPlottableJsonArray(rows)
        assertEquals(listOf("bundled", "savedNasa", "sessionNasa", "unverifiedOrigin", "unverifiedOrigin"),
            (0 until data.length()).map { data.getJSONObject(it).getString("origin") })
        assertFalse(data.getJSONObject(1).getBoolean("bundled"))
        assertTrue(RechartsDashboardHtmlBuilder.buildHtml(rows).contains("const TOTAL_SAVED_NASA = 1;"))
    }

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
        val bundled = catalog.copy(toiId = "bundled", isLocalSnapshot = true, isBundledArchiveRecord = true,
            disposition = TfopwgDisposition.CONFIRMED, orbitalPeriodDays = 0.7)
        val confirmedWithoutPeriod = catalog.copy(toiId = "no period", disposition = TfopwgDisposition.CP,
            orbitalPeriodDays = null)
        val measuredMass = catalog.copy(toiId = "measured", planetRadiusEarth = null,
            planetMassEarth = 3.0, nasaMassProvenance = "Mass")
        val proxyMass = measuredMass.copy(toiId = "minimum", nasaMassProvenance = "Msini")
        val radiusRows = (0 until 1_000).map { catalog.copy(toiId = "fixture-$it") }
        val candidates = radiusRows + listOf(bundled, confirmedWithoutPeriod, measuredMass, proxyMass)
        val scope = RechartsDashboardHtmlBuilder.chartScope(candidates)
        assertEquals(1004, scope.inputRows)
        assertEquals(1002, scope.chartEligibleRows)
        assertEquals(1001, scope.radiusEligibleRows)
        assertEquals(1, scope.massEligibleRows)
        assertEquals(1, scope.bundledRows)
        assertEquals(2, scope.confirmedRows)
        assertEquals(1, scope.screeningRows)
        assertEquals(1002, scope.chartSample.size)
        assertTrue(measuredMass in scope.chartSample)
        assertFalse(proxyMass in scope.chartSample)
        val root = java.nio.file.Files.createTempDirectory("mixed-chart-test").toFile()
        try {
            com.synthesis.ui.screens.MixedDashboardDiskChart.create(root, candidates).use { disk ->
                assertEquals(1004L, disk.rows)
                assertEquals(1002L, disk.eligible)
                assertEquals(1004L, disk.radius.sumOf { it.sum() })
                assertEquals(1004L, disk.mass.sumOf { it.sum() })
                val pageSize = com.synthesis.ui.screens.MixedDashboardDiskChart.PAGE_SIZE
                val replay = (0L until disk.eligible step pageSize.toLong()).flatMap { disk.page(it) }
                assertEquals(scope.chartSample, replay)
                assertTrue(disk.page(999).any { it.toiId == "measured" })
                assertTrue(disk.page(disk.eligible).isEmpty())
            }
            assertTrue(root.listFiles().orEmpty().isEmpty())
        } finally { root.deleteRecursively() }
        val flagged = RechartsDashboardHtmlBuilder.buildPlottableJsonArray(listOf(catalog, bundled))
        assertFalse(flagged.getJSONObject(0).getBoolean("hasScreeningFlag"))
        assertTrue(flagged.getJSONObject(1).getBoolean("hasScreeningFlag"))
        assertFalse(flagged.getJSONObject(0).has("score"))
        assertEquals(scope.chartSample, RechartsDashboardHtmlBuilder.chartScope(candidates).chartSample)
    }

    @Test fun failedOrCancelledBuildDoesNotExposePartialIndex() {
        val root = java.nio.file.Files.createTempDirectory("mixed-chart-cancel-test").toFile()
        try {
            var steps = 0
            assertThrows(java.util.concurrent.CancellationException::class.java) {
                com.synthesis.ui.screens.MixedDashboardDiskChart.create(root, List(10) { catalog.copy(toiId = "fixture-$it") }) {
                    if (++steps == 4) throw java.util.concurrent.CancellationException()
                }
            }
            assertTrue(root.listFiles().orEmpty().isEmpty())
            com.synthesis.ui.screens.MixedDashboardDiskChart.create(root, listOf(catalog)).use { disk ->
                val html = RechartsDashboardHtmlBuilder.buildHtml(disk.page(0))
                assertTrue(html.contains("const TOTAL_CHART_ELIGIBLE = 1;"))
                assertTrue(html.contains("const RAW_EXOPLANETS = [{"))
            }
        } finally { root.deleteRecursively() }
    }
    @Test fun durableChartReopensReconcilesAndRejectsChangedScopeOrCorruption() {
        val root = java.nio.file.Files.createTempDirectory("mixed-chart-durable-test").toFile()
        val firstScope = "a".repeat(64)
        val newScope = "b".repeat(64)
        val rows = List(711) { catalog.copy(toiId = "fixture-$it") }
        val cache = com.synthesis.ui.screens.MixedDashboardDiskChart
        try {
            cache.publish(root, firstScope, rows).close()
            assertNull(cache.reopen(root, newScope))
            val preserved = root.listFiles().orEmpty().single()
            // The producer must not ask for catalogue rows when unchanged.
            cache.publish(root, firstScope, Iterable { error("must reopen the durable cache before joining") }).use { restored ->
                assertEquals(711L, restored.rows)
                assertEquals(711L, restored.radius.sumOf { it.sum() })
                assertEquals(rows[700], restored.page(700).first())
                assertEquals(11, restored.page(700).size)
                assertTrue(RechartsDashboardHtmlBuilder.buildHtml(restored.page(700)).contains("fixture-710"))
            }
            assertTrue(preserved.isDirectory)
            assertThrows(java.util.concurrent.CancellationException::class.java) {
                cache.publish(root, newScope, rows) { throw java.util.concurrent.CancellationException() }
            }
            cache.reopen(root, firstScope)?.close() ?: error("previous generation lost on canceled replacement")
            assertEquals(1, root.listFiles().orEmpty().size)
            val index = preserved.resolve("offsets")
            java.io.RandomAccessFile(index, "rw").use { it.seek(9); it.writeByte(123) }
            assertNull(cache.reopen(root, firstScope)) // same length offset mutation
            cache.publish(root, firstScope, rows).close()
            val records = preserved.resolve("records")
            java.io.RandomAccessFile(records, "rw").use { it.setLength(it.length() - 1) }
            assertNull(cache.reopen(root, firstScope))
            cache.publish(root, firstScope, rows).close()
            val manifest = preserved.resolve("manifest")
            manifest.appendText(" ")
            assertNull(cache.reopen(root, firstScope))
        } finally { root.deleteRecursively() }
    }

    @Test fun combinedArchiveIncludesNonPlottableRowsAndFiltersAcrossAllDurablePages() {
        val root = java.nio.file.Files.createTempDirectory("mixed-archive-all").toFile()
        val scope = "c".repeat(64)
        val rows = List(711) { n -> catalog.copy(
            toiId = if (n % 2 == 0) "Twin $n" else "Other $n",
            ticId = "TIC $n",
            archiveObjectKey = "PS:fixture-$n",
            orbitalPeriodDays = if (n % 2 == 0) null else catalog.orbitalPeriodDays,
        ) }
        val cache = com.synthesis.ui.screens.MixedDashboardDiskChart
        try {
            cache.publishArchive(root, scope, rows).close()
            assertNull(cache.reopen(root, scope)) // cannot mistake all rows for chart-only scope
            cache.publishArchive(root, scope, Iterable { error("must reopen the all-row index") }).use { archive ->
                assertEquals(711L, archive.rows)
                assertEquals(355L, archive.eligible)
                assertEquals(rows[699], archive.filterPage(699, 30, null).rows.first())
                val search = com.synthesis.domain.model.matchingArchiveSearch("Twin")
                val expected = rows.filter(search)
                val first = archive.filterPage(0, 30, search)
                val next = archive.filterPage(requireNotNull(first.nextOffset), 30, search)
                val tail = archive.filterPage(330, 30, search)
                assertEquals(356L, first.matching)
                assertEquals(expected.take(30), first.rows)
                assertEquals(expected.drop(30).take(30), next.rows)
                assertEquals(expected.drop(330), tail.rows)
                assertNull(tail.nextOffset)
                assertTrue(tail.rows.all { it.orbitalPeriodDays == null })
            }
        } finally { root.deleteRecursively() }
    }

}
