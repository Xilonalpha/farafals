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

    @Test fun coldMetadataCountsOnlyCompleteDiskSnapshotWithoutOpeningTheCompatibilityList() {
        val path = folder.root.resolve("cold/nasa.json")
        val verified = fixture()
        NasaArchiveDiskSnapshot(path).write(verified)
        val reopened = NasaArchiveDiskSnapshot(path, restoreByteAllowance = {
            error("Metadata must not materialize candidate list")
        })
        assertEquals(NasaArchiveDiskSnapshot.GenerationMetadata(observed, 1, verified.rawTableCounts),
            reopened.latestVerifiedMetadata(current))
        val corrupt = path.resolveSibling("nasa.json.diskverified")
        corrupt.writeText("""{"retrievedMillis":${observed + 10},"rows":[""")
        assertEquals(observed + 10, reopened.latestGeneration(current))
        assertEquals(observed, reopened.latestVerifiedMetadata(current)?.retrievedMillis)
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            reopened.latestVerifiedMetadata(current) { throw kotlinx.coroutines.CancellationException() }
        }
        path.delete()
        assertNull(reopened.latestVerifiedMetadata(current))
    }

    @Test fun corruptEqualTimestampFileNeverShadowsVerifiedMixedSourceOrEmitsDuplicateRows() {
        val path = folder.root.resolve("collision/nasa.json")
        val verified = fixture()
        val disk = NasaArchiveDiskSnapshot(path)
        disk.write(verified)
        val good = path.readBytes()
        path.resolveSibling("nasa.json.diskverified").writeBytes(good)
        // The competing original can emit a complete row, but has no valid document tail.
        path.writeText(good.decodeToString().dropLast(1))
        assertEquals(observed, disk.latestGeneration(current))
        assertEquals(NasaArchiveDiskSnapshot.GenerationMetadata(observed, 1, verified.rawTableCounts),
            disk.latestVerifiedMetadata(current))
        val rows = mutableListOf<com.synthesis.domain.model.ExoplanetCandidate>()
        val tois = mutableListOf<String>()
        disk.visitForMix(observed, {}, rows::add, tois::add)
        assertEquals(verified.rows, rows)
        assertEquals(verified.sourceToiIds.toList(), tois)
        fun digest() = java.security.MessageDigest.getInstance("SHA-256")
        val expected = digest().apply {
            update(java.nio.ByteBuffer.allocate(8).putLong(good.size.toLong()).array())
            update(good)
        }.digest()
        val actual = digest()
        disk.addMixedSourceDigest(observed, actual) {}
        assertArrayEquals(expected, actual.digest())
    }

    @Test fun legacyGenerationsAreNotPromotedAndOriginalBytesSurviveV3Import() {
        val files = folder.newFolder("legacy")
        val v1 = files.resolve("nasa_archive_v1.json")
        val v2DiskOnly = files.resolve("nasa_archive_v2.json.diskverified")
        val historical = fixture(observed - 10)
        NasaArchiveDiskSnapshot(v1).write(historical)
        NasaArchiveDiskSnapshot(v2DiskOnly).write(historical)
        val v1Bytes = v1.readBytes()
        val v2Bytes = v2DiskOnly.readBytes()
        val v3 = NasaArchiveDiskSnapshot(files.resolve("nasa_archive_v3.json"))
        assertTrue(v3.hasLegacyArchiveOnDisk())
        assertNull(v3.latestGeneration(current))
        assertNull(v3.latestVerifiedMetadata(current))
        assertNull(v3.browseUnfiltered(historical.retrievedMillis, 0, 1))
        v3.write(fixture())
        assertEquals(observed, v3.latestVerifiedMetadata(current)?.retrievedMillis)
        assertArrayEquals(v1Bytes, v1.readBytes())
        assertArrayEquals(v2Bytes, v2DiskOnly.readBytes())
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

    @Test fun exactJointDensitySurvivesLegacyScatterCapAndTracksIneligibleValues() {
        val path = folder.root.resolve("density.json")
        val disk = NasaArchiveDiskSnapshot(path, restoreByteAllowance = { 0 })
        val template = fixture().rows.single().copy(officialToiId = null, radiusProvenance = "NASA_PSCOMPPARS")
        val rows = (1..1205).map { i ->
            template.copy(archiveObjectKey = "PS:fixture $i", toiId = "Fixture $i",
                orbitalPeriodDays = when (i) { 1202 -> 10.0; 1203, 1205 -> null; 1204 -> 1000.0; else -> 0.6 },
                planetRadiusEarth = when (i) { 1202 -> 4.0; 1203 -> 0.5; 1205 -> null; else -> 1.0 },
                radiusProvenance = if (i == 1204) "NASA_CALCULATED" else "NASA_PSCOMPPARS")
        }
        disk.write(NasaArchiveSnapshot(observed, mapOf("pscomppars" to 1205, "toi" to 1, "cumulative" to 1), rows))
        assertNull(disk.read(current))
        val page = requireNotNull(disk.browse(observed, 0, 1, { true }))
        val result = page.periodRadiusDensity
        assertEquals(1, page.rows.size)
        assertEquals(1201L, result.cells[0][2]) // all rows above the 600 plotted-point legacy budget count here
        assertEquals(1L, result.cells[2][4]) // 10 d and 4 Earth radii fall in their upper buckets
        assertEquals(1L, result.cells[4][5]) // a calculated radius is not chart-eligible
        assertEquals(1L, result.cells[5][1])
        assertEquals(1L, result.cells[5][5])
        assertEquals(1202L, result.pairedRows)
        assertEquals(1L, result.periodOnlyRows)
        assertEquals(1L, result.radiusOnlyRows)
        assertEquals(1L, result.neitherRows)
        assertEquals(page.matchingRows, result.cells.sumOf { it.sum() })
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

    @Test fun persistentBrowseMatchesFullScanAcrossOffsetsAndRejectsStaleAndCorruptInputs() {
        val file=folder.root.resolve("indexed.json")
        val cache=folder.root.resolve("indexed.json.browse-index")
        val sample=fixture()
        val rows=(1..1205).map { ordinal ->
            sample.rows.single().copy(toiId="Indexed ${ordinal.toString().padStart(4,'0')}",
                archiveObjectKey="fixture:$ordinal",orbitalPeriodDays=ordinal.toDouble(), officialToiId=null)
        }
        val snapshot=sample.copy(rawTableCounts=sample.rawTableCounts + ("pscomppars" to 1205),rows=rows)
        val disk=NasaArchiveDiskSnapshot(file,restoreByteAllowance={0})
        disk.write(snapshot)
        val expected=disk.browse(observed,1199,20,{ true })
        assertEquals(expected,disk.browseUnfiltered(observed,1199,20))
        assertTrue(cache.isFile)
        val initial=cache.readBytes()

        val opened=NasaArchiveDiskSnapshot(file,restoreByteAllowance={0})
        var checks=0
        assertEquals(expected,opened.browseUnfiltered(observed,1199,20) { checks++ })
        assertTrue("Persistent seek decoded all rows: $checks checks",checks < 40)
        assertArrayEquals(initial,cache.readBytes())
        assertEquals(1205L,opened.browseUnfiltered(observed,1205,1)?.offset)
        assertNull(opened.browseUnfiltered(observed,1206,1))
        assertEquals(2L,opened.browse(observed,0,20,{ (it.orbitalPeriodDays ?: 0.0) in 1204.0..1205.0 })?.matchingRows)

        cache.writeBytes(initial.copyOf(initial.size-2))
        assertEquals(expected,opened.browseUnfiltered(observed,1199,20))
        assertArrayEquals(initial,cache.readBytes())
        java.io.RandomAccessFile(cache,"rw").use { raf ->
            // Tamper with the requested row in the derived data, not its metadata.
            raf.seek(8)
            val indexStart=raf.readLong()
            raf.seek(indexStart+1199*44L)
            val pos=raf.readLong()
            raf.seek(pos); raf.writeByte('!'.code)
        }
        assertEquals(expected,opened.browseUnfiltered(observed,1199,20))
        disk.write(snapshot.copy(rows=rows.map { it.copy(toiId=it.toiId.replace("Indexed","Updated")) }))
        assertTrue(opened.browseUnfiltered(observed,1199,20)!!.rows.first().toiId.startsWith("Updated"))
        val data=file.readBytes()
        file.writeBytes(data.copyOf(data.size-2))
        assertNull(opened.browseUnfiltered(observed,1199,20))
    }

    @Test fun cancellationDoesNotPublishBrowseIndex() {
        val file=folder.root.resolve("cancel.json")
        val disk=NasaArchiveDiskSnapshot(file)
        disk.write(fixture())
        var checks=0
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            disk.browseUnfiltered(observed,0,1) {
                if (++checks > 2) throw kotlinx.coroutines.CancellationException("test")
            }
        }
        assertFalse(folder.root.resolve("cancel.json.browse-index").exists())
        assertTrue(folder.root.listFiles()!!.none { it.name.endsWith(".pending") })
        assertEquals(1L,disk.browseUnfiltered(observed,0,1)?.totalRows)
    }
}
