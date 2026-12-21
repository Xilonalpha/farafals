package com.synthesis.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class InvestigationGaiaCheckpointTest {
    @get:Rule val folder = TemporaryFolder()

    private fun response(sql: String, expected: Int): JsonObject = JsonObject().apply {
        val count = sql.startsWith("SELECT COUNT")
        add("metadata", JsonArray().apply { repeat(if (count) 1 else 7) { add(JsonObject()) } })
        add("data", JsonArray().apply {
            if (count) add(JsonArray().apply { add(expected) })
            else {
                val limit = Regex("""TOP (\d+)""").find(sql)!!.groupValues[1].toInt()
                val after = Regex("""source_id > (\d+)""").find(sql)!!.groupValues[1].toInt()
                repeat(limit) { n -> add(JsonArray().apply {
                    add(after + n + 1)
                    add(12.0); add(89.9); repeat(4) { add(0) }
                }) }
            }
        })
    }

    @Test fun interruptedQueryResumesWithoutRepeatingCompletedNetworkPagesAndMatchesColdRun() = runBlocking {
        val root = folder.newFolder()
        val networkPages = mutableListOf<String>()
        val resumedIds = mutableListOf<Int>()
        var fail = true
        var liveCounts = 0
        val receipts = mutableListOf<InvestigationTapPageReceipt>()
        suspend fun runQuery() {
            walkInvestigationGaiaCone(12.0, 89.9, false, query = {
                if (it.startsWith("SELECT COUNT")) liveCounts++ else {
                    if (fail && "source_id > 2 " in it) throw IOException("deliberate interruption")
                    networkPages.add(it)
                }
                response(it, expected = 5)
            }, pageSize = 2, checkpoint = InvestigationGaiaCheckpoint(root),
                onPageReceipt = { receipts.add(it) }) { resumedIds.add(it[0].asInt) }
        }
        try {
            runQuery()
            fail("Expected interruption")
        } catch (_: IOException) {}
        assertEquals(listOf(1, 2), resumedIds)
        val firstReceipt = receipts.single()
        assertFalse(firstReceipt.pagesReused)
        receipts.clear()
        resumedIds.clear()
        fail = false
        runQuery()
        assertEquals(firstReceipt.copy(pagesReused = true), receipts.first())
        assertEquals(listOf(0L, 2L, 4L), receipts.map { it.afterExclusive })
        assertEquals(listOf(2L, 4L, 5L), receipts.map { it.lastInclusive })
        assertEquals(5, receipts.sumOf { it.numberOfRows })
        val note = com.google.gson.JsonParser.parseString(receipts.first().asArchiveNote()).asJsonObject
        assertEquals(firstReceipt.retrievedAt.toString(), note.get("pageRetrievedAtUtc").asString)
        assertTrue(note.get("replayedFromCheckpoint").asBoolean)
        val cold = mutableListOf<Int>()
        walkInvestigationGaiaCone(12.0, 89.9, false, query = { response(it, expected = 5) },
            pageSize = 2) { cold.add(it[0].asInt) }
        assertEquals(cold, resumedIds)
        assertEquals(listOf(1, 2, 3, 4, 5), resumedIds)
        assertEquals(3, networkPages.size)
        assertEquals(3, liveCounts)
    }

    @Test fun corruptedOrMismatchedPageNeverSuppliesRows() {
        val root = folder.newFolder()
        val checkpoint = InvestigationGaiaCheckpoint(root)
        val rows = JsonArray().apply { add(JsonArray().apply { add(12) }) }
        checkpoint.write("query", 42, rows)
        assertEquals(rows, checkpoint.read("query", 42))
        assertNull(checkpoint.read("query", 7))
        assertNull(checkpoint.read("other query", 42))
        val page = root.listFiles()!!.single()
        page.writeText(page.readText().replace("[[12]]", "[[13]]"))
        assertNull(checkpoint.read("query", 42))
    }

    @Test fun expiredPageCleanupDoesNotTouchSealedArchiveOrUnrelatedFiles() {
        val root = folder.newFolder()
        val checkpoint = InvestigationGaiaCheckpoint(root)
        val rows = JsonArray().apply { add(JsonArray().apply { add(12) }) }
        checkpoint.write("old", 1, rows)
        val old = root.listFiles()!!.single()
        val staleTime = java.time.Instant.now().minusSeconds(25 * 60 * 60L).toEpochMilli()
        assertTrue(old.setLastModified(staleTime))
        checkpoint.write("recent", 1, rows)
        val unrelated = java.io.File(root, "unrelated.json").apply { writeText("{}") }
        val archive = java.io.File(root, "${"0".repeat(64)}.jsonl").apply { writeText("{}") }
        assertTrue(unrelated.setLastModified(staleTime))
        assertTrue(archive.setLastModified(staleTime))
        checkpoint.pruneExpired()
        assertFalse(old.exists())
        assertTrue(unrelated.exists())
        assertTrue(archive.exists())
        assertEquals(rows, checkpoint.read("recent",1))
    }

    @Test fun streamedEligibilityIsExactAcrossLegacyWindowBoundary() {
        val counts = InvestigationArchiveCoverage()
        repeat(24_001) { counts.row(if (it % 2 == 0) 12.0 else Double.NaN, false) }
        assertEquals(24_001L, counts.rows)
        assertEquals(12_001L, counts.finiteMeasurements)
        assertEquals(0L, counts.verifiedEventTimes)
    }
}
