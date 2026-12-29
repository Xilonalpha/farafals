package com.synthesis.data.repository

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class InvestigationHorizonsTableTest {
    @Test fun preservesAllRealObserverAndVectorRows() {
        for (type in listOf("OBSERVER", "VECTORS")) {
            val text = requireNotNull(javaClass.getResourceAsStream("/catalog_limits/horizons-${type.lowercase()}-mars.json"))
                .bufferedReader().use { JsonParser.parseReader(it).asJsonObject.get("result").asString }
            val rows = parseInvestigationHorizonsTable(text, type)
            assertEquals(15, rows.size)
            assertTrue(rows.last().contains("2024-Jan-15"))
        }
    }

    @Test fun rejectsInvalidReorderedAndTruncatedCalendarRows() {
        val begin = "\$\$SOE"
        val end = "\$\$EOE"
        val valid = "$begin\n2024-Feb-29 23:59, 1,\n2024-Mar-01 00:00, 2,\n$end"
        assertEquals(2, parseInvestigationHorizonsTable(valid, "OBSERVER").size)
        for (invalid in listOf(
            valid.replace("Feb-29", "Feb-30"),
            valid.replace("Feb-29", "Mar-02"),
            valid.replace("Mar-01 00:00", "Feb-29 23:59"),
            valid.replace("00:00, 2,", "00:00,"),
            valid.replace("23:59", "24:00"),
        )) {
            assertThrows(IllegalStateException::class.java) {
                parseInvestigationHorizonsTable(invalid, "OBSERVER")
            }
        }
        assertEquals(2, parseInvestigationHorizonsTable(
            "$begin\n1582-Oct-04 00:00, 1,\n1582-Oct-15 00:00, 2,\n$end", "OBSERVER",
        ).size)
        assertThrows(IllegalStateException::class.java) {
            parseInvestigationHorizonsTable(valid.replace("2024-Feb-29", "1582-Oct-11"), "OBSERVER")
        }
    }

    @Test fun rejectsMissingTerminatorAndUnexpectedContinuation() {
        val begin = "\$\$SOE"
        val end = "\$\$EOE"
        assertThrows(IllegalStateException::class.java) {
            parseInvestigationHorizonsTable("$begin\n2460310.5, epoch,\n", "VECTORS")
        }
        assertThrows(IllegalStateException::class.java) {
            parseInvestigationHorizonsTable("$begin\n2460310.5, epoch,\n X = 5,\n$end", "VECTORS")
        }
    }
}
