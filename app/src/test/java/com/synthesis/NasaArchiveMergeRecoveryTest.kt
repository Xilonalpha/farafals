package com.synthesis

import com.synthesis.data.repository.exoplanet.NasaArchiveDiskSpool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NasaArchiveMergeRecoveryTest {
    @get:Rule val folder = TemporaryFolder()

    private val counts = mapOf("pscomppars" to 4, "toi" to 7, "cumulative" to 9)

    private suspend fun stageAll(spool: NasaArchiveDiskSpool) {
        counts.forEach { (table, count) ->
            spool.stage(table) { emit ->
                if (table == "toi") emit(null, "TOI-123.45")
                count
            }
        }
    }

    @Test fun fullyCountedCohortResumesOfflineAndRetainsOriginalTime() = runBlocking {
        val dir = folder.newFolder()
        val now = System.currentTimeMillis()
        NasaArchiveDiskSpool(dir, 1_000_000, recoverable = true).use {
            stageAll(it)
            it.retainVerifiedCohort(now)
            // Closing before merge simulates interruption after complete validated acquisition.
        }
        NasaArchiveDiskSpool(dir, 1_000_000, recoverable = true).use {
            assertEquals(NasaArchiveDiskSpool.Receipt(now, counts), it.restoreVerifiedCohort(now + 1000, null))
            var sawToi = false
            it.withMergeIndex(counts) { index -> sawToi = index.hasSourceToi("TOI-123.45") }
            assertTrue(sawToi)
            it.published()
        }
        assertFalse(dir.exists())
    }

    @Test fun unsealedCorruptedAndSupersededCohortsCannotReplacePublishedSnapshot() = runBlocking {
        val now = System.currentTimeMillis()
        for (case in listOf("unsealed", "corrupt", "superseded")) {
            val dir = folder.newFolder()
            NasaArchiveDiskSpool(dir, 1_000_000, recoverable = true).use {
                stageAll(it)
                if (case != "unsealed") it.retainVerifiedCohort(now)
            }
            if (case == "corrupt") {
                val toi = java.io.File(dir, "toi.jsonl")
                toi.writeText(toi.readText().replace("TOI-123.45", "TOI-123.46"))
            }
            if (case == "unsealed") {
                // Simulate process death before close: a partial source table survives without receipt.
                check(dir.mkdirs())
                java.io.File(dir, "toi.jsonl").writeText("not verified")
            }
            NasaArchiveDiskSpool(dir, 1_000_000, recoverable = true).use {
                assertNull(it.restoreVerifiedCohort(now + 1000, if (case == "superseded") now else null))
                assertTrue(dir.listFiles()!!.isEmpty())
            }
        }
    }
}
