package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterResidualsTest {
    @Test fun masksOnlyFixedTransitWindowsAndKeepsOriginalSamples() {
        val known = HunterEphemeris(42, 2.0, 1000.0, 2.0)
        val rows = (0..1000).map { i -> RawFitsCadence(1000 + i / 120.0, 1.0, i / 1e5, .001) }
        val remaining = HunterResiduals.apply(rows, listOf(known))
        assertTrue(HunterResiduals.usable(remaining, rows.size))
        assertTrue(remaining.size < rows.size)
        assertTrue(remaining.all { it in rows })
        assertTrue(remaining.none { kotlin.math.abs(Math.IEEEremainder(it.btjd - known.epochBtjd, known.periodDays)) <= 2.0 / 24 })
        assertEquals(remaining, HunterResiduals.apply(remaining, listOf(known)))
        assertFalse(HunterResiduals.usable(remaining.take(300), rows.size))
    }

    @Test fun exhaustedLegacyCursorCannotBlockNewSearchButNewCheckpointResumes() {
        val pair = HunterSectorPair.SOUTH_97_98
        val oldScope = "scope_${pair.name}_"
        val newScope = HunterResiduals.checkpointScope(pair)
        val historic = mapOf(oldScope + "cursor" to 999_999_999L, oldScope + "digest" to "same")
        assertNotEquals(oldScope, newScope)
        assertEquals(0L, HunterResiduals.resumeCursor(historic[newScope + "digest"] as? String, "same",
            historic[newScope + "cursor"] as? Long ?: 0L))
        assertEquals(42L, HunterResiduals.resumeCursor("same", "same", 42))
        assertEquals(0L, HunterResiduals.resumeCursor("old", "new", 42))
    }

    @Test fun noUncheckedUnknownMaskAndResidualNeedsExtraEpoch() {
        assertFalse(HunterResiduals.canMask(false, false))
        assertTrue(HunterResiduals.canMask(true, false))
        assertTrue(HunterResiduals.canMask(false, true))
        assertTrue(HunterResiduals.coveragePass(1, 3))
        assertFalse(HunterResiduals.coveragePass(2, 3))
        assertTrue(HunterResiduals.coveragePass(2, 4))
        assertTrue(HunterResiduals.minimumSde(2) >= HunterResiduals.minimumSde(1))
    }
}
