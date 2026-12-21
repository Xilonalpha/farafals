package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterBoundarySplitTest {
    private val rows = (-100..100).map {
        RawFitsCadence(100.0 + it / 100.0, 1.0, 0.0, .001)
    }
    private fun split(epoch: Double) = requireNotNull(HunterResiduals.splitRowsWithoutSharedWindows(
        rows, HunterEphemeris(1L, 2.0, epoch, 4.0)
    ))

    @Test fun straddlingPrimaryCannotSupplyCadencesToBothHalves() {
        val (left, right) = split(100.0)
        assertTrue(left.last().btjd < 99.92)
        assertTrue(right.first().btjd > 100.08)
        assertEquals(184, left.size + right.size)
    }

    @Test fun straddlingQuarterPhaseControlIsAlsoRemoved() {
        assertEquals(split(100.0), split(99.5))
        val (left, right) = split(99.75)
        assertEquals(rows, left + right)
    }

    @Test fun shadowCancellationRunsWithinFirstCadencePreparation() {
        var calls = 0
        assertThrows(InterruptedException::class.java) {
            HunterCoherentShadow.search(rows, rows.map { it.copy(btjd = it.btjd + 10) },
                2.0, 1.0, 3.0, doubleArrayOf(.02)) {
                if (++calls == 2) throw InterruptedException()
            }
        }
        assertEquals(2, calls)
    }
}
