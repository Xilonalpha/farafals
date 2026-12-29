package com.synthesis

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.data.repository.exoplanet.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NasaArchiveDiskIndexedTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun sqliteMergeWritesCompleteSnapshotAndRestoresWithoutReadingAllRows() {
        val dir = folder.root
        val now = 1_700_000_000_000L
        val ps = (1..3).map {
            requireNotNull(mapNasaConfirmed(ConfirmedExoplanetDto(plName="Fixture $it b", ticId="TIC $it", plOrbPer=10.0),now))
        }
        val tois = listOf(requireNotNull(mapNasaToi(
            TessObjectOfInterestDto(toi=101.01, tid=1, plOrbPer=10.02, tfopwgDisp="CP"), now)))
        val file = dir.resolve("nasa.json")
        val disk = NasaArchiveDiskSnapshot(file)
        val counts = mapOf("pscomppars" to 3,"toi" to 1,"cumulative" to 1)
        NasaSqliteMergeIndex(dir.resolve("staged.sqlite")).use { index ->
            index.build {
                ps.forEach { index.insert("pscomppars",it) }
                tois.forEach { index.insert("toi",it); index.addSourceToi(requireNotNull(it.officialToiId)) }
            }
            val published = disk.writeMerged(now,counts,index)
            assertEquals(mergeNasaArchive(ps,tois,emptyList()), published.rows)
            val read = NasaArchiveDiskSnapshot(file,restoreByteAllowance={0})
            assertNull(read.read(now)) // Eager restore disabled; page still available.
            val one = requireNotNull(read.readPage(now,0,2))
            assertEquals(2L, one.nextOffset)
            assertEquals(2,one.rows.size)
            val two = requireNotNull(read.readPage(now,2,2))
            assertNull(two.nextOffset)
            assertEquals(published.offlineRows(),one.rows+two.rows)
            assertNull(read.readPage(now+1,0,2))
            val original = file.readBytes()
            val rejection = assertThrows(NasaArchiveDiskOnlyException::class.java) {
                read.writeMerged(now,counts,index)
            }
            assertEquals(counts, rejection.rawCounts)
            assertArrayEquals(original,file.readBytes())
            val archive = dir.resolve("nasa.json.diskverified")
            assertEquals(rejection.stagedBytes, archive.length())
            val diskOnly = NasaArchiveDiskSnapshot(archive, restoreByteAllowance={0})
            val page = requireNotNull(diskOnly.readPage(now, 0, 3))
            val tail = requireNotNull(diskOnly.readPage(now, requireNotNull(page.nextOffset), 3))
            assertEquals(3L, page.nextOffset)
            assertNull(tail.nextOffset)
            assertEquals(published.offlineRows(), page.rows + tail.rows)
            assertEquals(4, (page.rows + tail.rows).map { it.archiveObjectKey }.toSet().size)
            assertEquals("TOI-101.01", tail.rows.single().officialToiId)
        }
    }
    @Test fun archiveRefreshPublicationDoesNotConsultTheCompatibilityMaterializationBudget() {
        val dir = folder.newFolder()
        val now = 1_700_000_000_000L
        val file = dir.resolve("nasa.json")
        val disk = NasaArchiveDiskSnapshot(file, restoreByteAllowance = {
            error("Disk publication must not consult the whole-list materialization budget")
        })
        val counts = mapOf("pscomppars" to 3, "toi" to 1, "cumulative" to 1)
        val rows = (1..3).map {
            requireNotNull(mapNasaConfirmed(ConfirmedExoplanetDto(
                plName = "Disk row $it b", ticId = "TIC $it", plOrbPer = 10.0 + it
            ), now))
        }
        NasaSqliteMergeIndex(dir.resolve("staged.sqlite")).use { index ->
            index.build { rows.forEach { index.insert("pscomppars", it) } }
            assertEquals(3, disk.publishMergedOnDisk(now, counts, index))
            assertEquals(now, disk.latestGeneration(now))
            assertEquals(rows[2].archiveObjectKey, disk.readPage(now, 2, 1)?.rows?.single()?.archiveObjectKey)
            val before = file.readBytes()
            assertThrows(kotlinx.coroutines.CancellationException::class.java) {
                disk.publishMergedOnDisk(now, counts, index) { throw kotlinx.coroutines.CancellationException() }
            }
            assertArrayEquals(before, file.readBytes())
        }
    }


    @Test fun failedCreationRollsBackPartialSchemaAndAllowsReopening() {
        val file = folder.root.resolve("conflict.sqlite")
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file,null).use {
            it.execSQL("CREATE TABLE toi_offers(id INTEGER PRIMARY KEY)")
        }
        assertThrows(android.database.SQLException::class.java) { NasaSqliteMergeIndex(file).close() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file,null).use {
            it.rawQuery("SELECT name FROM sqlite_master WHERE name='src'",null).use { c -> assertFalse(c.moveToNext()) }
            it.execSQL("DROP TABLE toi_offers")
        }
        NasaSqliteMergeIndex(file).close()
    }
}
