package com.synthesis.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InvestigationSimbadArchiveTest {
    @get:Rule val folder = TemporaryFolder()

    private fun response(sql: String, expected: Int): JsonObject = JsonObject().apply {
        val count = sql.startsWith("SELECT COUNT")
        add("metadata", JsonArray().apply { repeat(if (count) 1 else 6) { add(JsonObject()) } })
        add("data", JsonArray().apply {
            if (count) add(JsonArray().apply { add(expected) })
            else {
                val limit = Regex("""TOP (\d+)""").find(sql)!!.groupValues[1].toInt()
                val after = Regex("""oid > (\d+)""").find(sql)!!.groupValues[1].toInt()
                repeat(limit) { n -> add(JsonArray().apply {
                    add(after + n + 1)
                    add("fixture object")
                    repeat(4) { add(0) }
                }) }
            }
        })
    }

    @Test fun sameExactAliasPredicateScopesCountAndEveryPageWithoutJoinDuplication() = runBlocking {
        var countRequests = 0
        val pageRequests = mutableListOf<String>()
        val expected = "FROM basic WHERE (main_id LIKE '%O''Brien%' OR oid IN (SELECT oidref FROM ident WHERE id = 'O''Brien'))"
        assertEquals(expected, investigationSimbadRegion(" O'Brien "))
        val rows = readInvestigationSimbadMatches("O'Brien", pageSize = 2, query = { sql ->
            if (sql.startsWith("SELECT COUNT")) {
                countRequests++
                assertEquals("SELECT COUNT(*) $expected", sql)
            } else {
                pageRequests += sql
                assertTrue(sql.contains("$expected AND oid > "))
                assertTrue(sql.endsWith("ORDER BY oid ASC"))
            }
            response(sql, 3)
        })
        assertEquals(listOf(1,2,3), rows.map { it[0].asInt })
        assertEquals(2, countRequests)
        assertEquals(2, pageRequests.size)
        assertTrue(pageRequests.last().contains("oid > 2 "))
    }

    @Test fun simbadDiskIngestCanResumeAndSealAll20001Records() = runBlocking {
        val root = folder.newFolder()
        val cache = InvestigationGaiaCheckpoint(java.io.File(root, "checkpoint"))
        val archiveDir = java.io.File(root, "out")
        val expected = 20_001
        val requests = mutableListOf<String>()
        var failTransfer = true
        var restored = 0
        val receipts = mutableListOf<InvestigationTapPageReceipt>()
        suspend fun run(): InvestigationArchiveWriter.Seal = InvestigationArchiveWriter(archiveDir, "sim", JsonObject()).use { store ->
            val count = walkInvestigationSimbadMatches("M 31", pageSize = 1000, checkpoint = cache, onPage = { if (it) restored++ },
                onPageReceipt = { receipts.add(it); store.sourceTrailer(it.asArchiveNote()) },
                query = { sql ->
                    if (!sql.startsWith("SELECT COUNT")) {
                        if (failTransfer && "oid > 1000 " in sql) throw IOException("deliberate interruption")
                        requests += sql
                    }
                    response(sql, expected)
                }) { row -> store.row(JsonObject().apply { addProperty("oid", row[0].asString) }) }
            store.seal(count)
        }
        try {
            run()
            fail("Expected interruption")
        } catch (_: IOException) {}
        assertTrue(archiveDir.listFiles()!!.isEmpty())
        val firstReceipt = receipts.single()
        receipts.clear()
        failTransfer = false
        val sealed = run()
        assertEquals(1, restored)
        assertEquals(firstReceipt.copy(pagesReused = true), receipts.first())
        assertEquals(20_001, receipts.sumOf { it.numberOfRows })
        assertEquals(21, requests.size)
        assertEquals(20_001L, sealed.rows)
        java.io.File(archiveDir, sealed.name).inputStream().use { verifyInvestigationArchive(it) }
        assertFalse(investigationSimbadEndpoints.filter { it.isMirror }.any { it.canSupportScopedEmpty })
    }

    @Test fun investigationDispatchReachesProviderChainEvenWhenPrimaryTapIsOffline() = runBlocking {
        var warnings = 0
        val requests = mutableListOf<String>()
        val fixture = requireNotNull(javaClass.getResourceAsStream("/simbad_sesame/idia-m31.txt")).readBytes()
        val resolved = dispatchInvestigationSimbad(" M31 ", { warnings++ }, primaryTapOnline = false) { target ->
            requests += target
            parseInvestigationSesame(fixture.inputStream(), target).first
        }
        assertEquals(listOf("M31"), requests)
        assertEquals(1, warnings)
        assertEquals("M 31", resolved?.canonicalName)
        assertTrue(resolved?.reportedCache == true)
        assertNull(dispatchInvestigationSimbad("   ", { error("Do not probe invalid input") }, false) {
            error("Must not call a provider with an invalid query")
        })
        val tap = dispatchInvestigationSimbad("M31", { error("Primary probe was healthy") }, true) { target ->
            requests += target
            "selected TAP provider chain"
        }
        assertEquals("selected TAP provider chain", tap)
        assertEquals(listOf("M31", "M31"), requests)
    }

    @Test fun officialCdSSesameM31RetainsCachedResolverAndExactPosition() {
        val raw = requireNotNull(javaClass.getResourceAsStream("/simbad_sesame/idia-m31.txt")).bufferedReader().use { it.readText() }
        val (position, retained) = parseInvestigationSesame(raw.byteInputStream(), "M31")
        assertEquals("M 31", position.canonicalName)
        assertEquals(10.6847083, position.raDegrees, 0.0)
        assertEquals(41.26875, position.decDegrees, 0.0)
        assertTrue(position.reportedCache)
        assertEquals(raw, retained)
        assertThrows(IllegalStateException::class.java) {
            parseInvestigationSesame(raw.byteInputStream(), "M33")
        }
        assertThrows(IllegalStateException::class.java) {
            parseInvestigationSesame(raw.replace("#=Si=Simbad", "#=N=NED").byteInputStream(), "M31")
        }
        assertThrows(IllegalStateException::class.java) {
            parseInvestigationSesame(raw.substringBefore("#====Done").byteInputStream(), "M31")
        }
        assertEquals("https://vizier.idia.ac.za/viz-bin/nph-sesame/-o/S?M%2031",
            investigationSesameUrl("vizier.idia.ac.za","M 31"))
    }
}
