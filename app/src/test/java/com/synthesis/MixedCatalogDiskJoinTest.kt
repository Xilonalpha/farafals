package com.synthesis

import com.synthesis.data.repository.exoplanet.MixedCatalogDiskJoin
import com.synthesis.data.repository.exoplanet.NasaArchiveDiskSnapshot
import com.synthesis.data.repository.exoplanet.NasaArchiveSnapshot
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.ui.screens.MixedDashboardDiskChart
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MixedCatalogDiskJoinTest {
    private val ts = 100L
    private fun row(name: String, host: String, key: String?, toi: String? = null,
                    local: Boolean = false, disposition: TfopwgDisposition = TfopwgDisposition.CONFIRMED) =
        ExoplanetCandidate(name, "TIC $host", disposition, ExoplanetCatalogSource.KEPLER,
            orbitalPeriodDays = 1.0, transitDurationHours = null, transitDepthPpm = null,
            planetRadiusEarth = 1.0, planetMassEarth = null, insolationEarthFlux = null,
            equilibriumTempK = null, stellarTessMagnitude = null, stellarDistancePc = null,
            stellarEffTempK = null, stellarRadiusSun = null, createdDate = null, lastUpdated = null,
            worthInvestigatingScore = 0f, earthSimilarityIndex = null, isInHabitableZone = false,
            anomalyType = null, discoveryMethod = null, officialToiId = toi, archiveTable = "test",
            archiveRetrievedAtMillis = ts, isLocalSnapshot = local, archiveObjectKey = key)

    @Test fun exactJoinSuppressesFallbackByEventButNotDifferentPlanetFromSameHost() {
        val root = Files.createTempDirectory("mixed-join-test").toFile()
        try {
            val archive = List(1_200) { n -> row("archive %04d".format(n), "${10_000+n}", "PS:$n") }
            val named = row("A named", "111", "PS:named", "TOI-111.01")
            val sibling = row("B sibling", "111", "LOCAL:sibling", "TOI-111.02", local = true)
            val snapshot = NasaArchiveDiskSnapshot(root.resolve("nasa.json"))
            snapshot.write(NasaArchiveSnapshot(ts, mapOf("pscomppars" to 1201, "toi" to 2, "cumulative" to 1),
                archive + named, setOf("TOI-111.01", "TOI-112.01")))
            MixedCatalogDiskJoin(root).use { join ->
                join.build {
                    snapshot.visitForMix(ts, {}, ::official, ::sourceToi)
                    offline(row("Duplicate fallback", "111", "PS:named", "TOI-111.01", true))
                    offline(row("Not in emitted rows", "112", "TOI:112.01", "TOI-112.01", true))
                    offline(row("Retain local reference", "300", "PS:local", local = true))
                    pure(sibling)
                    pure(row("Anonymous same host", "111", "LOCAL:anonymous", local = true))
                    pure(row("Not a candidate", "444", "LOCAL:FP", disposition = TfopwgDisposition.FP))
                }
                join.read { MixedDashboardDiskChart.create(root, it) }.use { chart ->
                    assertEquals(1203L, chart.rows)
                    assertEquals(1203L, chart.eligible)
                    val names = (0L until chart.eligible step 50L).flatMap { chart.page(it).map { r -> r.toiId } }
                    assertEquals((archive.map { it.toiId } + named.toiId + sibling.toiId +
                        "Retain local reference").toSet(), names.toSet())
                    assertEquals(1203, names.distinct().size)
                }
            }
            assertEquals(listOf("nasa.json"), root.list()!!.toList())
        } finally { root.deleteRecursively() }
    }

    @Test fun truncatedSnapshotNeverExposesAJoin() {
        val root = Files.createTempDirectory("mixed-join-truncation").toFile()
        try {
            val file = root.resolve("nasa.json")
            val snapshot = NasaArchiveDiskSnapshot(file)
            snapshot.write(NasaArchiveSnapshot(ts, mapOf("pscomppars" to 1, "toi" to 1, "cumulative" to 1),
                listOf(row("A", "111", "PS:A"))))
            file.writeText(file.readText().dropLast(2))
            MixedCatalogDiskJoin(root).use { join ->
                assertThrows(Exception::class.java) {
                    join.build { snapshot.visitForMix(ts, {}, ::official, ::sourceToi) }
                }
                assertThrows(IllegalStateException::class.java) { join.read { it.count() } }
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun localTimingHypothesesSurviveNamedHostAndRemainSeparateByPeriod() {
        val root = Files.createTempDirectory("mixed-periods").toFile()
        try {
            val local = row("Unknown","111",null,local=true,disposition=TfopwgDisposition.UNKNOWN)
                .copy(catalogSource=ExoplanetCatalogSource.PURE_TIC_CATALOG)
            MixedCatalogDiskJoin(root).use { join ->
                join.build {
                    sourceToi("TOI-111.01")
                    official(row("A","111","PS:b","TOI-111.01"))
                    for (period in listOf(2.0,2.0,3.0,null,0.0)) pure(local.copy(orbitalPeriodDays=period))
                }
                val rows = join.read { it.toList() }
                assertEquals(listOf(1.0,2.0,3.0),rows.map { it.orbitalPeriodDays })
                assertTrue(rows.drop(1).all { it.officialToiId == null && it.disposition == TfopwgDisposition.UNKNOWN })
            }
        } finally { root.deleteRecursively() }
    }
}
