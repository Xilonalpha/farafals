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
