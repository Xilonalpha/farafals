package com.synthesis.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InvestigationArchiveProcessingTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun gaiaArchiveKeepsAll20001RowsAndUsesOnlyBoundedTAPpages() = runBlocking {
        var largest = 0
        val expected = 20_001
        val directory = folder.newFolder()
        val sealed = InvestigationArchiveWriter(directory, "gaia", JsonObject()).use { store ->
            val rows = walkInvestigationGaiaCone(12.0, 89.9, false, query = { sql ->
                val count = sql.startsWith("SELECT COUNT")
                JsonObject().apply {
                    add("metadata", JsonArray().apply { repeat(if (count) 1 else 7) { add(JsonObject()) } })
                    add("data", JsonArray().apply {
                        if (count) add(JsonArray().apply { add(expected) })
                        else {
                            val limit = Regex("""TOP (\d+)""").find(sql)!!.groupValues[1].toInt()
                            val after = Regex("""source_id > (\d+)""").find(sql)!!.groupValues[1].toInt()
                            largest = maxOf(largest, limit)
                            repeat(limit) { n -> add(JsonArray().apply {
                                add(after+n+1)
                                add(12.0); add(89.9); repeat(4) { add(0) }
                            }) }
                        }
                    })
                }
            }) { row ->
                store.row(JsonObject().apply { addProperty("sourceId", row[0].asString) })
            }
            assertEquals(expected.toLong(), rows)
            store.seal(rows)
        }
        assertEquals(500, largest)
        assertEquals(20_001L, sealed.rows)
        val file = java.io.File(directory, sealed.name)
        file.inputStream().use(::verifyArchive)
        val ending = file.useLines { it.last() }
        assertEquals(20_001L, JsonParser.parseString(ending).asJsonObject.get("rowCount").asLong)
    }

    private fun verifyArchive(stream: java.io.InputStream) = verifyInvestigationArchive(stream)

    @Test fun horizonsIteratorHasNo20000RowCeiling() {
        val lines = sequence {
            yield("JPL contract test: generated sequential epochs, not observations.")
            yield("\$\$SOE")
            repeat(20_001) { yield("${2450000 + it}.5, UTC unspecified, 1,2,3,") }
            yield("\$\$EOE")
            yield("Output units: test only")
        }
        val directory = folder.newFolder()
        val stored = InvestigationArchiveWriter(directory, "horizons", JsonObject()).use { archive ->
            val n = walkInvestigationHorizonsTable(lines, "VECTORS", archive::sourceHeader, archive::sourceTrailer) {
                archive.row(JsonObject().apply { addProperty("csv", it) })
            }
            archive.seal(n)
        }
        assertEquals(20_001L, stored.rows)
        java.io.File(directory, stored.name).inputStream().use(::verifyArchive)
    }

    @Test fun interruptedAndTamperedArchivesAreNotTreatedAsComplete() {
        val directory = folder.newFolder()
        InvestigationArchiveWriter(directory, "cancel", JsonObject()).use {
            it.row(JsonObject().apply { addProperty("data", "original") })
        }
        assertEquals(0, directory.listFiles()!!.size)
        val sealed = InvestigationArchiveWriter(directory, "success", JsonObject()).use {
            it.row(JsonObject().apply { addProperty("data", "original") })
            it.seal(1)
        }
        val file = java.io.File(directory, sealed.name)
        file.writeText(file.readText().replace("original", "tampered"))
        assertThrows(IllegalStateException::class.java) { file.inputStream().use(::verifyArchive) }
        assertThrows(IllegalStateException::class.java) {
            boundedHorizonsLines("a".repeat(65_537).reader()).iterator().next()
        }
    }
    @Test fun writerAndVerifierUseSameUtf8LineBoundaryWithoutReplacingPriorArchive() {
        val dir = folder.newFolder()
        val acceptedLimit = 1_048_576
        val overhead = """{"data":""}""".toByteArray(Charsets.UTF_8).size + 1
        val count = (acceptedLimit - overhead) / 2
        val tail = "a".repeat((acceptedLimit - overhead) % 2)
        fun row(value: String) = JsonObject().apply { addProperty("data",value) }
        val exact = "é".repeat(count) + tail
        val sealed = InvestigationArchiveWriter(dir, "stable", JsonObject()).use {
            it.row(row(exact))
            it.seal(1)
        }
        val file = java.io.File(dir,sealed.name)
        file.inputStream().use(::verifyArchive)
        val frozen = file.readBytes()
        InvestigationArchiveWriter(dir, "stable", JsonObject()).use {
            assertThrows(IllegalStateException::class.java) { it.row(row(exact+"a")) }
            assertThrows(IllegalStateException::class.java) { it.seal(0) }
        }
        assertArrayEquals(frozen,file.readBytes())
        assertEquals(1,dir.listFiles()!!.size)
    }

    @Test fun smallScopesRetainAllRowsAndLargeOnesNeverFeedBiasedPrefix() {
        val window = InvestigationAnalysisWindow<Int>()
        repeat(1_346) { window.add(it, 700) }
        assertEquals(1_346, window.completeRows().size)
        assertFalse(window.deferred)
        repeat(20_001 - 1_346) { window.add(it, 700) }
        assertTrue(window.deferred)
        assertTrue(window.completeRows().isEmpty())
        val byteLimited = InvestigationAnalysisWindow<Int>(maximumRows = 10, byteBudget = 100)
        byteLimited.add(1, 60)
        byteLimited.add(2, 60)
        assertTrue(byteLimited.deferred)
        assertTrue(byteLimited.completeRows().isEmpty())
    }
}
