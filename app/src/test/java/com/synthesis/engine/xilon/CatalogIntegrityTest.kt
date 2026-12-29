package com.synthesis.engine.xilon

import org.junit.Assert.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test

class CatalogIntegrityTest {
    private val audit = InternationalCatalogAudit
    private val source = audit.sources(0.0,0.0).first()
    private fun parse(csv:String) = audit.parse(source,csv,0.0,0.0,source.urls.first())
    private val header = "main_id,otype,ra,dec\n"

    @Test fun simbadConePrefilterPreservesExactConeAndKeyset() {
        val ordinary = audit.sources(10.0,20.0).single { it.name == "SIMBAD" }
        val original = ordinary.query
        assertTrue(original.contains("ra BETWEEN "))
        assertTrue(original.contains("dec BETWEEN "))
        assertTrue(original.contains("1=CONTAINS(POINT('ICRS',ra,dec),CIRCLE('ICRS',10.0,20.0,${1.0/60.0}))"))
        ordinary.urls.forEach { base ->
            val initial = audit.pageUrl(ordinary,base,null).toHttpUrl().queryParameter("QUERY").orEmpty()
            val next = audit.pageUrl(ordinary,base,"21416815").toHttpUrl().queryParameter("QUERY").orEmpty()
            assertTrue(initial.contains("ra BETWEEN ") && initial.contains("dec BETWEEN "))
            assertTrue(initial.endsWith("AND oid IS NOT NULL ORDER BY oid ASC"))
            assertTrue(next.endsWith("AND oid IS NOT NULL AND oid > 21416815 ORDER BY oid ASC"))
        }
        // A rectangle crossing longitude zero or a pole must not clip the cone.
        for ((ra,dec) in listOf(0.001 to 0.0, 359.999 to 0.0, 180.0 to 89.999, 180.0 to -89.999)) {
            val query = audit.sources(ra,dec).single { it.name == "SIMBAD" }.query
            assertFalse(query.contains("ra BETWEEN "))
            assertTrue(query.contains("dec BETWEEN "))
            assertTrue(query.contains("CIRCLE('ICRS',$ra,$dec,${1.0/60.0})"))
        }
    }

    @Test fun rejectPartialTransfers() {
        audit.requireCompleteResponse(200,null)
        assertThrows(IllegalArgumentException::class.java) { audit.requireCompleteResponse(206,null) }
        assertThrows(IllegalArgumentException::class.java) { audit.requireCompleteResponse(200,"bytes 0-99/300") }
    }

    @Test fun ambiguousCoordinatesFailClosed() {
        assertTrue(runCatching { parse("main_id,otype,ra,dec,ra\na,Star,180,0,0") }.isFailure)
        assertTrue(runCatching { parse(header+"a,Star,0") }.isFailure)
    }

    @Test fun wrapAndMalformedRows() {
        val result=parse(header+"a,Star,359.999,0\nb,Star,NaN,0\n")
        assertEquals(1,result.rows.size)
        assertEquals("INCOMPLETE_POSITIONAL_RESULTS",result.status)
        assertEquals("NO_ROWS_RETURNED_NOT_EXCLUSION",parse(header).status)
    }

    @Test fun overflowIsVisible() {
        val result=parse(header+(1..51).joinToString("\n") { "id$it,Star,0,0" })
        assertEquals(51, result.rows.size)
        assertEquals(51, result.responseRows)
        assertEquals(51, result.providerPreviewLimit)
        assertEquals("TRUNCATED_POSITIONAL_RESULTS", result.status)
    }

    @Test fun fullBulkResponseDoesNotDropValidPositionalRowsAtFifty() {
        val bulk = audit.sources(0.0, 0.0).single { it.bulk }
        val csv = "name,planet_status,ra,dec\n" +
            (1..72).joinToString("\n") { "record$it,known,0,0" } +
            "\noutside,known,10,10"
        val result = audit.parse(bulk, csv, 0.0, 0.0, bulk.urls.single())
        assertEquals(72, result.rows.size)
        assertEquals(73, result.responseRows)
        assertNull(result.providerPreviewLimit)
        assertEquals("POSITIONAL_RESULTS_UNVERIFIED", result.status)
    }

    @Test fun pagedTapExceedsPreviewAndRequiresExplicitEnd() = kotlinx.coroutines.runBlocking {
        val requested = mutableListOf<String>()
        val source = audit.sources(0.0, 0.0).first()
        val base = source.urls.first()
        val result = audit.paged(source, base, 0.0, 0.0) { url ->
            requested += url
            val start = listOf(1, 52, 103, 114)[requested.lastIndex]
            val count = listOf(51, 51, 11, 0)[requested.lastIndex]
            val query = url.toHttpUrl().queryParameter("QUERY").orEmpty()
            if (start > 1) assertTrue(query.contains("oid > ${start-1}"))
            ("oid,main_id,otype,ra,dec\n" + (start until start+count).joinToString("\n") { "$it,id$it,Star,0,0" }) to url
        }
        assertEquals(113, result.rows.size)
        assertEquals(4, result.pagesReceived)
        assertEquals(true, result.scopeReachedEnd)
        assertNull(result.providerPreviewLimit)
        assertEquals("POSITIONAL_RESULTS_UNVERIFIED", result.status)
    }

    @Test fun pagedFailureRetainsOnlyPreviouslyVerifiedRows() = kotlinx.coroutines.runBlocking {
        val base = source.urls.first()
        for (fail in listOf("nonadvancing", "outage")) {
            var attempts = 0
            val result = audit.paged(source, base, 0.0, 0.0) { url ->
                attempts++
                if (attempts == 1) ("oid,main_id,otype,ra,dec\n1,A,Star,0,0\n2,B,Star,0,0") to url
                else if (fail == "outage") throw java.io.IOException("offline test control")
                else ("oid,main_id,otype,ra,dec\n3,C,Star,0,0\n2,D,Star,0,0") to url
            }
            assertEquals(2, attempts)
            assertEquals(2, result.rows.size)
            assertEquals(1, result.pagesReceived)
            assertEquals(false, result.scopeReachedEnd)
            assertEquals("INCOMPLETE_POSITIONAL_RESULTS", result.status)
        }
    }

    @Test fun persistedSweepResumesBeyondTwentyPagesAndCachesCompletedResult() = kotlinx.coroutines.runBlocking {
        val root = java.nio.file.Files.createTempDirectory("catalog-resume").toFile()
        val base = source.urls.first()
        val requested = mutableListOf<Int>()
        try {
            suspend fun load(url: String): Pair<String,String> {
                val query = url.toHttpUrl().queryParameter("QUERY").orEmpty()
                val after = Regex("oid > ([0-9]+)").find(query)?.groupValues?.get(1)?.toInt() ?: 0
                requested += after
                val line = if (after >= 23) "" else "${after+1},source${after+1},Star,0,0"
                return ("oid,main_id,otype,ra,dec\n" + line) to url
            }
            val first = audit.paged(source,base,0.0,0.0,root,read=::load)
            assertEquals(20,first.pagesReceived)
            assertEquals("20",first.continuationAfter)
            assertEquals(false,first.scopeReachedEnd)
            assertEquals("NEXT_SLICE_AVAILABLE",first.continuationReason)
            requested.clear()
            val resumed = audit.paged(source,base,0.0,0.0,root,read=::load)
            assertEquals(listOf(0,20,21,22,23),requested)
            assertEquals(true,resumed.scopeReachedEnd)
            assertEquals(20,resumed.restoredPages)
            assertEquals(23,resumed.rows.size)
            assertEquals(first.firstPageAtMillis,resumed.firstPageAtMillis)
            val cached = audit.paged(source,base,0.0,0.0,root) { error("Completed fresh checkpoint should be reused") }
            assertEquals(24,cached.restoredPages)
            assertEquals(resumed.checkedAtMillis,cached.checkedAtMillis)
            assertEquals(resumed.rows,cached.rows)
        } finally { root.deleteRecursively() }
    }

    @Test fun corruptedSuffixIsRefetchedAndChangedFirstPageNeverMergesOldRows() = kotlinx.coroutines.runBlocking {
        val root = java.nio.file.Files.createTempDirectory("catalog-damage").toFile()
        val base = source.urls.first()
        try {
            var revision = "old"
            val requests = mutableListOf<Int>()
            suspend fun read(url: String): Pair<String,String> {
                val q = url.toHttpUrl().queryParameter("QUERY").orEmpty()
                val after = Regex("oid > ([0-9]+)").find(q)?.groupValues?.get(1)?.toInt() ?: 0
                requests += after
                return ("oid,main_id,otype,ra,dec\n" + if (after >= 3) "" else "${after+1},$revision${after+1},Star,0,0") to url
            }
            audit.paged(source,base,0.0,0.0,root,pageBudget=2,read=::read)
            val damaged = root.walkTopDown().single { it.name == "1.page" }
            damaged.writeBytes(damaged.readBytes().also { it[22] = (it[22].toInt() xor 1).toByte() })
            requests.clear()
            val repaired = audit.paged(source,base,0.0,0.0,root,pageBudget=1,read=::read)
            assertEquals(listOf(0,1),requests)
            assertEquals(1,repaired.restoredPages)
            assertEquals(2,repaired.rows.size)

            revision = "new"
            val changed = audit.paged(source,base,0.0,0.0,root,read=::read)
            assertEquals(true,changed.scopeReachedEnd)
            assertTrue(changed.continuationReason.orEmpty().contains("SOURCE_CHANGED"))
            assertTrue(changed.rows.all { "new" in it && "old" !in it })
            assertTrue(root.listFiles().orEmpty().any { ".superseded-" in it.name })
        } finally { root.deleteRecursively() }
    }

    @Test fun esoUsesPublishedDatasetIdentityWhenObservationIdRepeats() = kotlinx.coroutines.runBlocking {
        val eso = audit.sources(0.0,0.0).single { it.name == "ESO ObsCore pointings" }
        val mirror = eso.urls.single()
        val csv = "obs_publisher_did,obs_id,target_name,s_ra,s_dec\n"
        val first = "ivo://eso.org/id?A'1"
        val second = "ivo://eso.org/id?B2"
        var n = 0
        val evidence = audit.paged(eso,mirror,0.0,0.0) { url ->
            val query = url.toHttpUrl().queryParameter("QUERY").orEmpty()
            val body = when(n++) {
                0 -> { assertTrue(query.contains("obs_publisher_did IS NOT NULL")); "$first,observation,X,0,0" }
                1 -> { assertTrue(query.contains("obs_publisher_did > 'ivo://eso.org/id?A''1'")); "$second,observation,X,0,0" }
                else -> { assertTrue(query.contains("obs_publisher_did > '$second'")); "" }
            }
            (csv + body) to url
        }
        assertEquals(2, evidence.rows.size)
        assertEquals(true,evidence.scopeReachedEnd)
        assertEquals(listOf(first,second),evidence.rows.map { org.json.JSONArray(it).getString(4) })
        assertTrue(evidence.coverageNote.orEmpty().contains("FK5/J2000"))
    }

    @Test fun refusedTapOverflowDoesNotMasqueradeAsEmptyContinuation() = kotlinx.coroutines.runBlocking {
        val base = source.urls.first()
        var n=0
        val result = audit.paged(source,base,0.0,0.0) { url ->
            val body = if (n++ == 0) "oid,main_id,otype,ra,dec\n1,A,Star,0,0"
                else "# QUERY_STATUS=OVERFLOW\noid,main_id,otype,ra,dec\n"
            body to url
        }
        assertEquals(1,result.rows.size)
        assertEquals("INCOMPLETE_POSITIONAL_RESULTS",result.status)
        assertEquals("1",result.continuationAfter)
        assertEquals(false,result.scopeReachedEnd)
        assertEquals("PAUSED_RESPONSE_IllegalArgumentException",result.continuationReason)
    }
    @Test fun freshTerminalPageCannotRefreshStalePopulationPrefix() = kotlinx.coroutines.runBlocking {
        val root = java.nio.file.Files.createTempDirectory("catalog-stale-prefix").toFile()
        val base = source.urls.first()
        try {
            val identity = listOf("catalog-pages-v1",source.name,source.table.orEmpty(),
                source.cursorColumn.orEmpty(),source.numericCursor.toString(),source.fields.joinToString(","),
                source.query,base).joinToString("\u0000")
            val journal = InternationalPageJournal(root,identity)
            val first = audit.pageUrl(source,base,null)
            val last = audit.pageUrl(source,base,"1")
            val header = "oid,main_id,otype,ra,dec\n"
            val now = System.currentTimeMillis()
            journal.append(InternationalPageJournal.Page(first,first,header+"1,Old,Star,0,0",now-60*60_000L))
            journal.append(InternationalPageJournal.Page(last,last,header,now))
            val requests = mutableListOf<String>()
            val result = audit.paged(source,base,0.0,0.0,root) { url ->
                requests += url
                (header + if (requests.size == 1) "2,New,Star,0,0" else "") to url
            }
            assertEquals(listOf(first,audit.pageUrl(source,base,"2")),requests)
            assertEquals(true,result.scopeReachedEnd)
            assertEquals(1,result.rows.size)
            assertTrue(result.rows.single().contains("New"))
            assertTrue(root.listFiles().orEmpty().any { ".superseded-" in it.name })
        } finally { root.deleteRecursively() }
    }
}
