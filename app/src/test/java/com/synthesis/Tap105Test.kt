package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.data.remote.api.hasTapProbeRow
import com.synthesis.data.remote.api.requireTapRows
import org.junit.Assert.*
import org.junit.Test

class Tap105Test {
    private fun json(s: String) = JsonParser.parseString(s).asJsonObject
    @Test fun probeRequiresActualRow() {
        assertTrue(json("""{"metadata":[{"name":"TIC"}],"data":[[123]]}""").hasTapProbeRow())
        assertFalse(json("""{"metadata":[{"name":"TIC"}],"data":[]}""").hasTapProbeRow())
        assertFalse(json("""{"metadata":[{"name":"TIC"}],"data":[[null]]}""").hasTapProbeRow())
    }
    @Test fun malformedResponsesRejected() {
        for (s in listOf("""{"error":"failed"}""", """{"data":[]}""", """{"metadata":[{}],"data":[[]]}""")) {
            assertTrue(runCatching { json(s).requireTapRows() }.isFailure)
        }
    }
    @Test fun positionalColumnsMustMatchNamesAndOrder() {
        val expected = listOf("source_id", "ra", "dec")
        val valid = json("""{"metadata":[{"name":"SOURCE_ID"},{"name":"ra"},{"name":"DEC"}],"data":[[1,10,20]]}""")
        assertEquals(1, valid.requireTapRows(expected).size())
        for (invalid in listOf(
            """{"metadata":[{"name":"source_id"},{"name":"dec"},{"name":"ra"}],"data":[[1,20,10]]}""",
            """{"metadata":[{"name":"source_id"},{},{"name":"dec"}],"data":[[1,10,20]]}""",
            """{"metadata":[{"name":"source_id"},{"name":null},{"name":"dec"}],"data":[[1,10,20]]}""",
            """{"metadata":[{"name":"source_id"},{"name":123},{"name":"dec"}],"data":[[1,10,20]]}""",
            """{"metadata":[{"name":"source_id"},{"name":"ra"},{"name":"ra"}],"data":[]}"""
        )) {
            assertThrows(IllegalArgumentException::class.java) { json(invalid).requireTapRows(expected) }
        }
        assertEquals(0, json("""{"metadata":[{"name":"SOURCE_ID"},{"name":"ra"},{"name":"dec"}],"data":[]}""")
            .requireTapRows(expected).size())
    }
}
