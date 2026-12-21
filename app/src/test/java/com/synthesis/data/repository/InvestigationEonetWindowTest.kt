package com.synthesis.data.repository

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class InvestigationEonetWindowTest {
    private val from = LocalDate.parse("2026-11-22")
    private val to = LocalDate.parse("2026-12-21")

    @Test fun retains35OfficialEventsAndUsesLatestInWindowSample() {
        val root = requireNotNull(javaClass.getResourceAsStream("/catalog_limits/eonet-open-30utc-days.json"))
            .bufferedReader().use { JsonParser.parseReader(it).asJsonObject }
        val events = parseInvestigationEonet(root, from, to)
        assertEquals(35, events.size)
        assertEquals(35, events.map { it.id }.toSet().size)
        val berg = events.single { it.id == "EONET_2736" }
        assertEquals(Instant.parse("2026-12-18T00:00:00Z"), berg.timestamp)
        assertEquals(725.0, requireNotNull(berg.magnitude), 0.0)
        assertEquals("NM^2", berg.magnitudeUnit)
    }

    @Test fun failsClosedForDuplicateClosedOrOutOfScopeRows() {
        fun parse(built: String) = parseInvestigationEonet(JsonParser.parseString(built).asJsonObject, from, to)
        val row = """{"id":"test","title":"Test","closed":null,"geometry":[{"date":"2026-12-01T22:00:00Z","type":"Point","coordinates":[10,20]}]}"""
        assertThrows(IllegalStateException::class.java) { parse("""{"events":[$row,$row]}""") }
        val closed = row.replace("\"closed\":null", "\"closed\":\"2026-12-03T00:00:00Z\"")
        assertThrows(IllegalStateException::class.java) { parse("""{"events":[$closed]}""") }
        val outdated = row.replace("2026-12-01", "2026-11-21")
        assertThrows(IllegalStateException::class.java) { parse("""{"events":[$outdated]}""") }
        assertEquals(0, parse("""{"events":[]}""").size)
    }
}
