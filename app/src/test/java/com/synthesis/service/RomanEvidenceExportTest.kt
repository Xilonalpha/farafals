package com.synthesis.service

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.Instant

class RomanEvidenceExportTest {
    private fun synthetic() = RomanArchiveReceipt("fixture-only", "fixture-product", "https://mast.stsci.edu/search",
        null, Instant.parse("2026-12-21T05:00:00Z"), "a".repeat(64), "WFI", "=not-a-formula", "L2", null, null, "CACHE")

    @Test fun excludesUnmeasuredProductHashAndScientificClaims() {
        val bytes = ByteArrayOutputStream().also { RomanEvidenceExport.writeJson(synthetic(), it) }
        val record = JsonParser.parseString(bytes.toString("UTF-8")).asJsonObject
        assertEquals("ARCHIVE_METADATA_ONLY", record["scope"].asString)
        assertEquals("NOT_ANALYZED", record["scientific_status"].asString)
        assertEquals("a".repeat(64), record["metadata_response_sha256"].asString)
        for (f in listOf("product_sha256", "observation_time_scale", "false_alarm_probability", "analysis_algorithm")) {
            assertTrue(record[f].isJsonNull)
        }
    }

    @Test fun csvEscapesFormulaAndSpoofedOriginIsRejected() {
        val bytes = ByteArrayOutputStream().also { RomanEvidenceExport.writeCsv(synthetic(), it) }
        assertTrue(bytes.toString("UTF-8").contains("\"'=not-a-formula\""))
        assertThrows(IllegalArgumentException::class.java) {
            synthetic().copy(sourceUrl = "https://mast.stsci.edu.example.org/search")
        }
    }
}
