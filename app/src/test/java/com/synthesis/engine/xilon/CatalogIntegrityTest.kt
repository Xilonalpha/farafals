package com.synthesis.engine.xilon

import org.junit.Assert.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test

class CatalogIntegrityTest {
    private val audit = InternationalCatalogAudit
    private val source = audit.sources(0.0,0.0).first()
    private fun parse(csv:String) = audit.parse(source,csv,0.0,0.0,source.urls.first())
    private val header = "main_id,otype,ra,dec\n"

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
}
