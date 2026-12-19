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
    @Test fun exactPublicEsaFixture() {
        val body = fixture("esa-ephem.txt")
        val rows = parseOfficialEsaEphemerides(body, date)
        assertEquals(4, rows.size)
        assertEquals(listOf("2026-12-19", "61393.000000", "20 55 38.700", "-16 54 50.39", "0.001\"", "0.000\"", "27.4"), rows.first())
        assertTrue(runCatching { parseOfficialEsaEphemerides(body.replace("Geocentric", "Other"), date) }.isFailure)
    }
}
