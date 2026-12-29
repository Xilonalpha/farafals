package com.synthesis.data.repository.terra

import com.google.gson.JsonParser
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class TerraInvestigationFeedsTest {
    private val now = Instant.parse("2026-12-21T20:25:00Z")
    private fun array(s: String) = JsonParser.parseString(s).asJsonArray
    private fun marine() = JsonParser.parseString(checkNotNull(javaClass.getResourceAsStream(
        "/terra/open-meteo-marine-20261221.json")).bufferedReader().use { it.readText() }).asJsonObject

    @Test fun archivedMarineProviderPayloadRetainsGridModelTimeAndConvertsCurrentSpeed() {
        val row = parseInvestigationMarine(marine(), 11.37, 142.59, now).single()
        assertEquals(2.64, row.value, 1e-12)
        assertEquals(11.375, checkNotNull(row.latitude), 1e-12)
        assertEquals(142.62502, checkNotNull(row.longitude), 1e-12)
        assertEquals(Instant.parse("2026-12-21T20:15:00Z").toEpochMilli(), row.timestamp)
        assertEquals(now.toEpochMilli(), row.retrievedAtMs)
        assertEquals("MODEL_VALIDITY", row.timeRole)
        assertEquals("WGS84", row.coordinateFrame)
        assertNull(row.altitude)
        assertTrue("Current=0.361 m/s" in row.normalizedData)
    }

    @Test fun marineRejectsStaleWrongPositionUnknownOffsetAndWrongHeightUnit() {
        assertTrue(parseInvestigationMarine(marine(), 11.37, 142.59, now.plusSeconds(1800)).isEmpty())
        assertTrue(parseInvestigationMarine(marine(), -11.37, 142.59, now).isEmpty())
        val missingOffset = marine().apply { remove("utc_offset_seconds") }
        assertTrue(parseInvestigationMarine(missingOffset, 11.37, 142.59, now).isEmpty())
        val wrongUnit = marine().apply { getAsJsonObject("current_units").addProperty("wave_height","ft") }
        assertTrue(parseInvestigationMarine(wrongUnit, 11.37, 142.59, now).isEmpty())
    }

    @Test fun noaaObjectArrayDoesNotExcludeOtherFeedsAndOnlyExactBandAndTimestampAreUsed() {
        val kp = array("""[{"time_tag":"2026-12-21T20:24:00","Kp":3.67},{"time_tag":"2026-12-21T22:00:00","Kp":8}]""")
        val wind = array("""[{"time_tag":"2026-12-21T20:20:00","active":true,"source":"SOLAR1","proton_speed":338}]""")
        val goes = array("""[{"time_tag":"2026-12-21T20:20:00Z","energy":"0.1-0.8nm","flux":1e-7},
              {"time_tag":"2026-12-21T20:25:00Z","energy":"0.05-0.4nm","flux":1e-4}]""")
        val rows = parseInvestigationNoaa(kp, wind, goes, now)
        assertEquals(listOf(3.67,1e-7), rows.map { it.value })
        assertEquals(listOf("AGGREGATE_PERIOD","OBSERVED_EVENT"), rows.map { it.timeRole })
        assertTrue(parseInvestigationNoaa(kp,wind,goes,now.plusSeconds(12*3600)).isEmpty())
    }

}
