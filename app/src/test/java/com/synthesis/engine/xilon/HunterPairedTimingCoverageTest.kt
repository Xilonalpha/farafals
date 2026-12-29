package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterPairedTimingCoverageTest {
    @Test fun oneAliasedCycleCannotAuthorizeAnOrbitalAction() {
        val short = HunterEphemeris(42, 2.0, 1000.0, 2.0)
        val long = short.copy(periodDays = 4.0)
        val possible = requireNotNull(HunterTceMatcher.compare(short, long, 999.9, 1003.9))
        assertEquals(2, possible.multiplier)
        assertFalse(HunterTceMatcher.hasPairedCoverage(possible, short, long, sequenceOf(1000.0, 1000.01, 1002.0)))
    }

    @Test fun gapAndInterleavedShortCyclesDoNotCountAsPredictedLongCoverage() {
        val long = HunterEphemeris(42, 4.0, 1000.0, 2.0)
        val short = long.copy(periodDays = 2.0)
        val positive = requireNotNull(HunterTceMatcher.compare(long, short, 999.9, 1020.0))
        assertTrue(positive.predictedLongEvents > 2)
        assertFalse(HunterTceMatcher.hasPairedCoverage(positive, long, short, sequenceOf(1000.0, 1000.01, 1002.0, 1006.0, 1018.0)))
        assertTrue(HunterTceMatcher.hasPairedCoverage(positive, long, short, sequenceOf(1000.0, 1004.01, 1006.0)))
    }
}
