package com.synthesis

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.repository.exoplanet.NasaArchiveDiskSnapshot
import com.synthesis.data.repository.exoplanet.NasaArchiveSnapshot
import com.synthesis.data.repository.exoplanet.mapNasaConfirmed
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NasaArchiveDiskSnapshotTest {
    @Rule @JvmField val folder = TemporaryFolder()

    private val observed=1_700_000_000_000L
    private val current=1_800_000_000_000L
    private fun fixture(fetched:Long=observed):NasaArchiveSnapshot {
        val row=requireNotNull(mapNasaConfirmed(ConfirmedExoplanetDto(
            plName="Test binary b",hostName="Test binary",ticId="TIC 123",
            circumbinaryFlag=1,plOrbPer=13.0,plRadE=1.2,plEqt=300.0,
            plBmassE=2.3,plBmassProv="M-R relationship",
            radiusReference="<a href=https://example.com/ref>Fixture source</a>"
        ),fetched)).copy(officialToiId="TOI-123.01")
        return NasaArchiveSnapshot(fetched,mapOf("pscomppars" to 1,"toi" to 2,"cumulative" to 3),listOf(row))
    }

    @Test fun diskRoundTripRetainsPhysicalEvidenceWithoutRefreshingTimestamp() {
        val path=folder.root.resolve("nested/nasa.json")
        val fresh=fixture()
        val writer=NasaArchiveDiskSnapshot(path)
        assertNull(writer.read(current))
        writer.write(fresh)
        val reopened=requireNotNull(NasaArchiveDiskSnapshot(path).read(current))
        assertEquals(fresh,reopened)
        val row=reopened.offlineRows().single()
        assertTrue(row.isLocalSnapshot)
        assertFalse(reopened.rows.single().isLocalSnapshot)
        assertEquals(observed,row.archiveRetrievedAtMillis)
        assertEquals("TOI-123.01",row.officialToiId)
        assertEquals("PS:test binary b",row.archiveObjectKey)
        assertEquals("M-R relationship",row.nasaMassProvenance)
        assertNull(row.planetMassEarth)
        assertTrue(row.isCircumbinary)
        assertTrue(row.parameterReferences.getValue("pl_rade").contains("https://example.com/ref"))
        assertEquals(setOf("nasa.json"),path.parentFile.list().orEmpty().toSet())
    }

    @Test fun incompleteOrInvalidReplacementCannotDestroyLastGoodSnapshot() {
        val path=folder.root.resolve("nasa.json")
        val disk=NasaArchiveDiskSnapshot(path)
        val good=fixture()
        disk.write(good)
        val before=path.readBytes()
        for (invalid in listOf(
            good.copy(rawTableCounts=mapOf("toi" to 2,"pscomppars" to 1)),
            good.copy(rows=good.rows+good.rows),
            good.copy(rows=emptyList()),
            good.copy(rows=good.offlineRows()),
            good.copy(rows=good.rows.map { it.copy(archiveRetrievedAtMillis=observed-1) }),
            good.copy(rows=good.rows.map { it.copy(archiveObjectKey=null) })
        )) {
            assertThrows(IllegalArgumentException::class.java) { disk.write(invalid) }
            assertArrayEquals(before,path.readBytes())
            assertEquals(good, NasaArchiveDiskSnapshot(path).read(current))
        }
    }

    @Test fun byteBudgetStopsOverlargeWriteWithoutReplacingGoodFile() {
        val path = folder.root.resolve("bounded.json")
        val good = fixture()
        NasaArchiveDiskSnapshot(path).write(good)
        val before = path.readBytes()
        val larger = good.copy(rows = good.rows.map {
            it.copy(parameterReferences = it.parameterReferences + ("test" to "x".repeat(32_768)))
        })
        val disk = NasaArchiveDiskSnapshot(path, maxBytes = before.size.toLong() + 1)
        assertThrows(IllegalStateException::class.java) { disk.write(larger) }
        assertArrayEquals(before, path.readBytes())
        assertEquals(good, disk.read(current))
        assertEquals(setOf("bounded.json"), path.parentFile.list().orEmpty().toSet())
    }

    @Test fun completeSpoolPublishesBeyondFormerCountAndIncompleteStagePreservesPreviousBytes() =
        kotlinx.coroutines.runBlocking {
            val path = folder.root.resolve("published.json")
            val disk = NasaArchiveDiskSnapshot(path)
            val good = fixture()
            disk.write(good)
            val before = path.readBytes()
            disk.newSpool().use { spool ->
                spool.stage("pscomppars") { emit ->
                    val count = 100_001
                    com.synthesis.data.repository.exoplanet.visitVerifiedArchivePages(
                        count, key = { it: String -> it },
                        visit = { key -> if (key == "000001") emit(good.rows.single(), null) },
                    ) { after ->
                        val start = (after?.toInt() ?: 0) + 1
                        (start..minOf(start + 499, count)).map { it.toString().padStart(6, '0') }
                    }
                    count
                }
                assertThrows(IllegalStateException::class.java) {
                    spool.materialize(observed, mapOf("pscomppars" to 100_001), Long.MAX_VALUE)
                }
                assertArrayEquals(before,path.readBytes())
                spool.stage("toi") { emit -> emit(null, "TOI-123.01"); 1 }
                spool.stage("cumulative") { 1 }
                val counts = mapOf("pscomppars" to 100_001,"toi" to 1,"cumulative" to 1)
                assertThrows(IllegalStateException::class.java) { spool.materialize(observed, counts, 0) }
                assertArrayEquals(before,path.readBytes())
                val updated = spool.materialize(observed, counts, Long.MAX_VALUE)
                assertEquals(100_001,updated.rawTableCounts.getValue("pscomppars"))
                disk.write(updated)
                assertEquals(updated,disk.read(current))
            }
            assertEquals(setOf("published.json"),path.parentFile.list().orEmpty().toSet())
        }

    @Test fun pageDoesNotRequireEagerRestoreAndRejectsBrokenTail() {
        val path = folder.root.resolve("page.json")
        val good = fixture()
        NasaArchiveDiskSnapshot(path).write(good)
        val bounded = NasaArchiveDiskSnapshot(path, restoreByteAllowance = { 0 })
        assertNull(bounded.read(current))
        assertEquals(good.offlineRows(), bounded.readPage(observed, 0, 1)?.rows)
        assertNull(bounded.readPage(observed, 2, 1))
        assertNull(bounded.readPage(observed + 1, 0, 1))
        val before = path.readBytes()
        path.writeBytes(before.copyOf(before.size - 2))
        assertNull(bounded.readPage(observed, 0, 1))
    }

    @Test fun latestDiskOnlyBrowseCountsAcrossAllMatchesAndKeepsBoundedPages() {
        val path = folder.root.resolve("browse.json")
        val disk = NasaArchiveDiskSnapshot(path, restoreByteAllowance = { 0 })
        val original = fixture()
        disk.write(original)
        val oldBytes = path.readBytes()
        val newest = observed + 1
        val rows = (1..77).map { i ->
            fixture(newest).rows.single().copy(toiId = "Fixture $i", archiveObjectKey = "PS:fixture $i",
                ticId = "TIC $i", officialToiId = null, isInHabitableZone = i % 2 == 0,
                orbitalPeriodDays = listOf(null,.25,1.0,10.0,100.0,1000.0)[(i / 2) % 6],
                planetRadiusEarth = when (i % 6) { 0 -> null; 1 -> 0.1; 2 -> 0.5; 3 -> 1.0; 4 -> 2.0; else -> 4.0 })
        }
        val diskOnly = folder.root.resolve("browse.json.diskverified")
        NasaArchiveDiskSnapshot(diskOnly).write(NasaArchiveSnapshot(newest,
            mapOf("pscomppars" to 77, "toi" to 1, "cumulative" to 1), rows))
        assertEquals(newest, disk.latestGeneration(current))
        assertEquals(observed, disk.latestGeneration(observed))
        assertNull(disk.read(current))
        val filter: (com.synthesis.domain.model.ExoplanetCandidate) -> Boolean = { it.isInHabitableZone }
        val first = requireNotNull(disk.browse(newest, 0, 30, filter))
        val last = requireNotNull(disk.browse(newest, 30, 30, filter))
        assertEquals(77L, first.totalRows)
        assertEquals(38L, first.matchingRows)
        assertEquals(listOf(0L, 13L, 0L, 13L, 0L), first.radiusBins)
        assertEquals(12L, first.missingRadiusRows)
        assertEquals(38L, first.confirmedRows)
        assertEquals(0L, first.unvettedRows)
        assertEquals(first.radiusBins, last.radiusBins)
        assertEquals(first.matchingRows, first.radiusBins.sum() + first.missingRadiusRows)
        assertEquals(listOf(7L,7L,6L,6L,6L),first.periodBins)
        assertEquals(6L, first.missingPeriodRows)
        assertEquals(first.periodBins,last.periodBins)
        assertEquals(first.missingPeriodRows,last.missingPeriodRows)
        assertEquals(first.matchingRows,first.periodBins.sum()+first.missingPeriodRows)
        assertEquals(30, first.rows.size)
        assertEquals(30L, first.nextOffset)
        assertNull(last.nextOffset)
        assertEquals(rows.filter(filter).map { it.copy(isLocalSnapshot = true) }, first.rows + last.rows)
        assertArrayEquals(oldBytes, path.readBytes())
        assertNull(disk.browse(newest + 1, 0, 30, filter))
        val zero = requireNotNull(disk.browse(newest, 0, 30, { false }))
        assertEquals(77L, zero.totalRows)
        assertEquals(0L, zero.matchingRows)
        assertTrue(zero.rows.isEmpty())
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            disk.browse(newest, 0, 30, filter) { throw kotlinx.coroutines.CancellationException() }
        }
        val bytes = diskOnly.readBytes()
        diskOnly.writeBytes(bytes.copyOf(bytes.size - 2))
        assertNull(disk.browse(newest, 0, 30, filter))
        assertEquals(original.offlineRows(), disk.browse(observed, 0, 30, { true })?.rows)
    }

    @Test fun corruptedOrFutureEntriesAreNeverAdvertisedAsValidCache() {
        val path=folder.root.resolve("nasa.json")
        val disk=NasaArchiveDiskSnapshot(path)
        disk.write(fixture())
        assertNull(disk.read(observed-1))
        path.writeText("{\"retrievedMillis\":")
        assertNull(NasaArchiveDiskSnapshot(path).read(current))
        path.writeText("{}")
        assertNull(NasaArchiveDiskSnapshot(path).read(current))
        path.writeText("null")
        assertNull(NasaArchiveDiskSnapshot(path).read(current))
    }
}
