package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.data.remote.api.*
import org.junit.Assert.*
import org.junit.Test

class HealthPayloadTest {
    private fun obj(s: String) = JsonParser.parseString(s).asJsonObject
    @Test fun emptyArraysAreAllowedButErrorsAreNot() {
        assertTrue(obj("""{"features":[]}""").probeArray("features"))
        assertFalse(obj("""{"features":null}""").probeArray("features"))
        assertFalse(obj("""{"features":[],"error":"quota"}""").probeArray("features"))
        assertFalse(obj("""{"current":[]}""").probeObject("current"))
        assertTrue(obj("""{"current":{"time":"12:00"}}""").probeObject("current"))
    }
    @Test fun solarFlares() {
        assertTrue(donkiProbe("[]"))
        assertTrue(donkiProbe("""[{"flrID":"test"}]"""))
        for (body in listOf("<html>error</html>", "{}", "[null]", "[{}]", "null", "")) {
            assertFalse(donkiProbe(body))
        }
    }
    @Test fun mars() {
        assertTrue(obj("""{"result":"Mars 499"}""").horizonsProbe())
        assertFalse(obj("""{"result":"Mars 499","error":"bad request"}""").horizonsProbe())
        assertFalse(obj("""{"result":"Venus 299"}""").horizonsProbe())
    }
}
