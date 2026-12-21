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
            val diskOnlyPage = NasaArchiveDiskSnapshot(archive, restoreByteAllowance={0}).readPage(now,0,3)
            assertEquals(published.offlineRows(),diskOnlyPage?.rows)
        }
    }
}
