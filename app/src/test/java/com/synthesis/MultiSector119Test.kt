package com.synthesis

import com.synthesis.engine.xilon.SectorCheck
import com.synthesis.engine.xilon.summarizeSectors
import org.junit.Assert.*
import org.junit.Test

class MultiSector119Test {
    private val first = SectorCheck("ONE_EVENT",1,"a",1,1)
    private val second = first.copy(sector=2,uri="b")
    private val missing = SectorCheck("DOWNLOAD_FAILED",3,"c")

    @Test fun repetitionRequiresSeparateObservations() {
        assertEquals("UNAVAILABLE",summarizeSectors(emptyList()).status)
        assertEquals("ONE_EVENT",summarizeSectors(listOf(first)).status)
        assertEquals("INVALID_PREDICTION",summarizeSectors(listOf(first,first)).status)
        val combined=summarizeSectors(listOf(first,second))
        assertEquals("REPEATED",combined.status)
        assertEquals(2,combined.supported)
        assertEquals(listOf(first,second),combined.details)
        assertNull(combined.uri)
    }

    @Test fun preserveConflictsAndUnavailability() {
        val noSignal=second.copy(status="NOT_RECOVERED",supported=0)
        val alert=second.copy(status="CONTROL_ALERT",control=1)
        assertEquals("PARTIAL",summarizeSectors(listOf(first,noSignal)).status)
        assertEquals("INCOMPLETE",summarizeSectors(listOf(first,second,missing)).status)
        assertEquals("CONTROL_ALERT",summarizeSectors(listOf(first,alert,missing)).status)
        assertEquals("INVALID_PREDICTION",summarizeSectors(listOf(first,second.copy(supported=2))).status)
        assertEquals("INVALID_PREDICTION",summarizeSectors(listOf(first,second.copy(uri="a"))).status)
        assertEquals("NO_COVERAGE",summarizeSectors(listOf(SectorCheck("NO_COVERAGE",1,"a"),SectorCheck("NO_COVERAGE",2,"b"))).status)
    }
}
