package com.synthesis

import com.synthesis.data.repository.xilon.XilonRepository
import org.junit.Assert.*
import org.junit.Test
import com.google.gson.JsonParser

class MastPeriodSelectionTest {
    @Test fun matchesOnlyOnePeriod() {
        assertEquals(1, XilonRepository.uniqueEventIndex(listOf(6.0, 10.1), 10.0))
        assertEquals(0, XilonRepository.uniqueEventIndex(listOf(10.1, 6.0), 10.0))
        assertNull(XilonRepository.uniqueEventIndex(listOf(10.1, 9.9), 10.0))
        assertNull(XilonRepository.uniqueEventIndex(listOf(null, 10.0), 10.0))
        assertNull(XilonRepository.uniqueEventIndex(listOf(20.0), 10.0))
        assertNull(XilonRepository.uniqueEventIndex(listOf(null, Double.NaN), 10.0))
        assertNull(XilonRepository.uniqueEventIndex(listOf(10.0), Double.POSITIVE_INFINITY))
    }

    @Test fun missingTargetRequiresSingleEvent() {
        assertNull(XilonRepository.uniqueEventIndex(emptyList(), null))
        assertNull(XilonRepository.uniqueEventIndex(listOf(2.0, 3.0), null))
        assertEquals(0, XilonRepository.uniqueEventIndex(listOf(null), null))
    }

    @Test fun daysRequireVerifiedDvtWhenUnitMissing() {
        val t = JsonParser.parseString("""{"fields":[
          {"colname":"PHASE   ","description":" column title: Phase using period and epoch"},
          {"colname":"LC_DETREND "},{"colname":"MODEL_INIT "}] }""").asJsonObject
        assertNull(XilonRepository.phaseEncoding(t, false))
        assertEquals("days", XilonRepository.phaseEncoding(t, true))
        val phase = t.getAsJsonArray("fields")[0].asJsonObject
        phase.addProperty("unit", "mystery")
        assertNull(XilonRepository.phaseEncoding(t, true))
        phase.addProperty("unit", "hours")
        assertEquals("hours", XilonRepository.phaseEncoding(t, true))
    }
}
