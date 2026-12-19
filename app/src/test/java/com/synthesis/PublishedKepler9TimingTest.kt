package com.synthesis

import com.synthesis.engine.exoplanet.PublishedKepler9Timing
import org.junit.Assert.*
import org.junit.Test

class PublishedKepler9TimingTest {
    private fun official() = checkNotNull(
        javaClass.getResourceAsStream("/kepler9-cds-vizier-table3.tsv")
    ).bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test fun liveCatalogReplayMatchesIndependentWeightedSolution() {
        val rows=PublishedKepler9Timing.parse(official())
        val result=PublishedKepler9Timing.fit(rows)
        assertEquals(71, rows.size)
        assertEquals(64, result.rows.size)
        assertEquals(19.246092388900173, result.periodDays, 1e-10)
        assertEquals(372.6572037245996, result.rmsMinutes, 1e-8)
        assertEquals(-615.9372272924884, result.rows.minOf { it.ocMinutes }, 1e-8)
        assertEquals(567.5212533088614, result.rows.maxOf { it.ocMinutes }, 1e-8)
        assertTrue(result.rows.all { it.timing.usable })
        assertEquals(65,result.csv().trimEnd().lines().size)
        assertTrue(result.csv().contains("BJD_TDB,2454900"))
        assertTrue(result.csv().contains("published_observed_timing_error_minutes"))
    }

    @Test fun emptyOrUnexpectedUnitCannotBeTreatedAsPublishedTiming() {
        assertThrows(IllegalArgumentException::class.java) { PublishedKepler9Timing.parse("<html>not a data file</html>") }
        val invalid=official().replaceFirst("\td\tmin\tmin", "\ts\tmin\tmin")
        assertThrows(IllegalArgumentException::class.java) { PublishedKepler9Timing.parse(invalid) }
    }
}