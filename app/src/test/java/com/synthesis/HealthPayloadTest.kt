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
        val response = requireNotNull(javaClass.getResourceAsStream(
            "/investigation_horizons_resume/mars-health-probe.json",
        )).bufferedReader().use { obj(it.readText()) }
        val sample = response.get("result").asString
        assertTrue(response.horizonsProbe())
        assertFalse(response.deepCopy().apply { addProperty("error", "bad request") }.horizonsProbe())
        assertFalse(response.deepCopy().apply { addProperty("result", sample.replace("Mars (499)", "Venus (299)")) }.horizonsProbe())
        assertFalse(response.deepCopy().apply { remove("signature") }.horizonsProbe())
        assertFalse(obj("""{"result":"Mars 499"}""").horizonsProbe())
    }
}
