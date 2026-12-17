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
}
