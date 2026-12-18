package com.synthesis.engine.xilon

import org.junit.Assert.*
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
        assertEquals(50,result.rows.size)
        assertEquals("TRUNCATED_POSITIONAL_RESULTS",result.status)
    }
}
