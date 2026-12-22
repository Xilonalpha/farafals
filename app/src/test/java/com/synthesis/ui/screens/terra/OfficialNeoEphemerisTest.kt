package com.synthesis.ui.screens.terra

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class OfficialNeoEphemerisTest {
    private val date = LocalDate.of(2026, 12, 19)
    private fun fixture(name: String) = checkNotNull(javaClass.getResourceAsStream("/officialneo/$name"))
        .bufferedReader().use { it.readText() }
    @Test fun exactPublicHorizonsFixture() {
        val json = fixture("horizons.json")
        val data = parseOfficialNeoVectors(json, "99942", 2440587.5 + date.toEpochDay())
        assertEquals(4, data.rows.size)
        assertTrue(data.target.startsWith("99942 Apophis"))
        assertTrue(runCatching { parseOfficialNeoVectors(json, "433", 2440587.5 + date.toEpochDay()) }.isFailure)
        assertTrue(runCatching { parseOfficialNeoVectors(json.replace("KM-S", "AU-D"), "99942", 2440587.5 + date.toEpochDay()) }.isFailure)
    }
    @Test fun exactPublicHorizonsSecondDateFixture() {
        val day = LocalDate.of(2026, 12, 22)
        val data = parseOfficialNeoVectors(fixture("horizons-2026-12-22.json"), "99942", 2440587.5 + day.toEpochDay())
        assertEquals(4, data.rows.size)
        assertTrue(data.rows.first()[1].startsWith("A.D. 2026-Dec-22"))
    }
    @Test fun contradictoryTdbCalendarIsRejected() {
        val json = fixture("horizons.json")
        val modified = json.replace(
            "2461393.500000000, A.D. 2026-Dec-19 00:00:00.0000",
            "2461393.500000000, A.D. 2026-Dec-20 00:00:00.0000"
        )
        assertNotEquals(json, modified)
        assertTrue(runCatching { parseOfficialNeoVectors(modified, "99942", 2440587.5 + date.toEpochDay()) }.isFailure)
    }
    @Test fun declinationCannotExceedPoleEvenWithValidComponents() {
        val body = fixture("esa-ephem.txt")
        for (invalid in listOf("-90 54 50.39", "+90  0  0.01")) {
            val modified = body.replaceFirst("-16 54 50.39", invalid)
            assertNotEquals(body, modified)
            assertTrue(runCatching { parseOfficialEsaEphemerides(modified, date) }.isFailure)
        }
        val pole = body.replaceFirst("-16 54 50.39", "-90 0 0.00")
        assertTrue(parseOfficialEsaEphemerides(pole, date).first()[3].startsWith("-90"))
    }
    @Test fun exactPublicEsaFixture() {
        val body = fixture("esa-ephem.txt")
        val rows = parseOfficialEsaEphemerides(body, date)
        assertEquals(4, rows.size)
        assertEquals(listOf("2026-12-19", "61393.000000", "20 55 38.700", "-16 54 50.39", "0.001\"", "0.000\"", "27.4"), rows.first())
        assertTrue(runCatching { parseOfficialEsaEphemerides(body.replace("Geocentric", "Other"), date) }.isFailure)
    }
}
