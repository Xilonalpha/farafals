package com.synthesis.data.repository

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class ExoMastTceLabelsTest {
    @Test fun preservesAllEightPublishedTceSpansForTic231717326() {
        val real = requireNotNull(javaClass.getResourceAsStream("/catalog_limits/exomast-tic231717326.json"))
            .bufferedReader().use { JsonParser.parseReader(it).asJsonObject }
        assertEquals(listOf(
            "s0001-s0069:TCE_1", "s0001-s0096:TCE_1", "s0064-s0064:TCE_1", "s0067-s0067:TCE_1",
            "s0087-s0087:TCE_1", "s0094-s0094:TCE_1", "s0097-s0097:TCE_1", "s0098-s0098:TCE_1"
        ), parseExoMastTceLabels(real))
    }

    @Test fun distinguishesNoRowsFromMalformedResponse() {
        fun parse(source: String) = parseExoMastTceLabels(JsonParser.parseString(source).asJsonObject)
        assertTrue(parse("""{"TCE":[]}""").isEmpty())
        assertThrows(IllegalStateException::class.java) { parse("{}") }
        assertThrows(IllegalArgumentException::class.java) { parse("""{"TCE":[7]}""") }
    }
}
