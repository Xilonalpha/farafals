package com.synthesis.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class InvestigationCatalogPagingTest {
    @Test fun gaiaKeepsExactIdsAndAllowsSubSizedServerPages() = runBlocking {
        var countCalls = 0
        val ids = listOf(9007199254740993L, 9007199254740995L, 9007199254740997L)
        val requested = mutableListOf<Long>()
        val rows = readInvestigationGaiaCone(12.0, -3.0, true, pageSize = 2, query = { sql ->
            assertTrue(sql.contains("gaiadr4.gaia_source"))
            val count = sql.startsWith("SELECT COUNT")
            val columns = if (count) 1 else 7
            JsonObject().apply {
                add("metadata", JsonArray().apply { repeat(columns) { add(JsonObject()) } })
                add("data", JsonArray().apply {
                    if (count) { countCalls++; add(JsonArray().apply { add(ids.size) }) }
                    else {
                        val cursor = Regex("""source_id > (\d+)""").find(sql)!!.groupValues[1].toLong()
                        requested.add(cursor)
                        add(JsonArray().apply {
                            add(JsonPrimitive(ids.first { it > cursor }))
                            add(12.0); add(-3.0); repeat(4) { add(0) }
                        })
                    }
                })
            }
        })
        assertEquals(ids, rows.map { it[0].asString.toLong() })
        assertEquals(listOf(0L, ids[0], ids[1]), requested)
        assertEquals(2, countCalls)
    }

    @Test fun gaiaConeGeometryHandlesWrapPoleAndBoundary() {
        assertTrue(insideInvestigationGaiaCone(359.9, 0.0, 0.05, 0.0))
        assertTrue(insideInvestigationGaiaCone(0.0, 89.95, 180.0, 89.95))
        assertTrue(insideInvestigationGaiaCone(0.0, 0.0, 0.25, 0.0))
        assertFalse(insideInvestigationGaiaCone(0.0, 0.0, 0.25001, 0.0))
        assertFalse(insideInvestigationGaiaCone(0.0, 0.0, 360.0, 0.0))
        assertFalse(insideInvestigationGaiaCone(0.0, 0.0, 0.0, Double.NaN))
    }

    @Test fun gaiaRejectsEntirePageBeforeEmittingIfOneRowIsOutside() = runBlocking {
        var emissions = 0
        fun envelope(columns: Int, rows: String) = JsonParser.parseString(
            """{"metadata":[${List(columns) { "{}" }.joinToString(",")}],"data":$rows}""",
        ).asJsonObject
        val error = runCatching {
            walkInvestigationGaiaCone(359.9, 0.0, false, query = { sql ->
                if (sql.startsWith("SELECT COUNT")) envelope(1, "[[2]]")
                else envelope(7, "[[1,0.05,0,0,0,0,0],[2,1.0,0,0,0,0,0]]")
            }) { emissions++ }
        }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("outside the requested ICRS cone"))
        assertEquals(0, emissions)
    }

    @Test fun simbadLiteralPatternControlsCannotBroadenSearch() {
        for (term in listOf("%", "A_B", "A\\B", "A%'B")) {
            val region = investigationSimbadRegion(term)
            assertFalse(region.contains("LIKE"))
            assertTrue(region.contains("main_id = '${term.replace("'", "''")}'"))
        }
        assertTrue(investigationSimbadRegion("M 31").contains("LIKE '%M 31%'"))
    }

    @Test fun noSuccessForDuplicateOrChangingCounts() = runBlocking {
        assertTrue(runCatching {
            readCountedCatalog({ 2 }, 100, 1, { _, _ -> listOf("duplicate") }, { it })
        }.isFailure)
        var calls = 0
        assertTrue(runCatching {
            readCountedCatalog({ ++calls }, 100, 1, { _, _ -> listOf("record") }, { it })
        }.isFailure)
        assertTrue(runCatching {
            readCountedCatalog({ 101 }, 100, 1, { _, _ -> error("Must not download") }, { _: String -> "" })
        }.isFailure)
    }

    @Test fun usgsUsesOneBasedOffsetsAndVerifiedWindow() = runBlocking {
        val offsets = mutableListOf<Int>()
        val from = Instant.ofEpochMilli(1_000)
        val to = Instant.ofEpochMilli(4_000)
        val result = readInvestigationUsgsWindow(from, to, { 3 }, { offset, limit ->
            offsets.add(offset)
            JsonParser.parseString("""{"type":"FeatureCollection","features":[
                ${(offset until offset + limit).joinToString(",") { """{"id":"id$it","properties":{"time":${4000-it*500}}}""" }}
            ]}""").asJsonObject
        }, 2)
        assertEquals(3, result.size)
        assertEquals(listOf(1, 3, 1, 3), offsets)
    }
    @Test fun sameCountButReplacedUsgsEventDoesNotMakeAVerifiedWindow() = runBlocking {
        var pageCalls = 0
        assertTrue(runCatching {
            readInvestigationUsgsWindow(Instant.ofEpochMilli(1000), Instant.ofEpochMilli(3000), { 2 }, { offset, _ ->
                pageCalls++
                val id = if (pageCalls == 4) "replacement" else "eq$offset"
                JsonParser.parseString("""{"type":"FeatureCollection","features":[
                    {"id":"$id","properties":{"time":${3000 - offset * 500}}}
                ]}""").asJsonObject
            }, pageSize = 1)
        }.isFailure)
        assertEquals(4, pageCalls)
    }

    @Test fun simbadEscapesLiteralAndPagesByStableOid() = runBlocking {
        var countCalls = 0
        val ids = listOf(10L, 15L, 20L)
        val rows = readInvestigationSimbadMatches("O'Brien", pageSize = 2, query = { sql ->
            assertTrue(sql.contains("LIKE '%O''Brien%'"))
            val count = sql.startsWith("SELECT COUNT")
            JsonObject().apply {
                add("metadata", JsonArray().apply { repeat(if (count) 1 else 6) { add(JsonObject()) } })
                add("data", JsonArray().apply {
                    if (count) { countCalls++; add(JsonArray().apply { add(ids.size) }) }
                    else {
                        val cursor = Regex("""oid > (\d+)""").find(sql)!!.groupValues[1].toLong()
                        for (id in ids.filter { it > cursor }.take(2)) add(JsonArray().apply {
                            add(JsonPrimitive(id))
                            repeat(5) { add(JsonPrimitive("column")) }
                        })
                    }
                })
            }
        })
        assertEquals(ids, rows.map { it[0].asString.toLong() })
        assertEquals(2, countCalls)
    }

    @Test fun exactTicNeverSubstitutesUnrelatedNumericDesignator() {
        assertEquals("231717326", exactInvestigationTic("TIC 000231717326"))
        assertEquals("3", exactInvestigationTic("TIC-3"))
        assertEquals("42", exactInvestigationTic("42"))
        assertNull(exactInvestigationTic("HD 209458"))
        assertThrows(IllegalArgumentException::class.java) { exactInvestigationTic("TIC 42 and TIC 43") }
    }
}
