package com.synthesis

import com.synthesis.engine.exoplanet.transitEpochRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TransitEpochRangeTest {
    @Test fun noThirtyEventTruncationForFastOrbitOverUserHorizon() {
        val epoch = 2450000.0
        val period = .3125
        val end = epoch + 14
        assertEquals((0L..44L).toList(),
            transitEpochRange(epoch, end, epoch, period).filter { epoch + it * period in epoch..end })
    }

    @Test fun negativeEpochsAndInclusiveBoundaryAreRetained() {
        assertEquals(listOf(-2L, -1L, 0L, 1L), transitEpochRange(99.0, 100.5, 100.0, .5)
            .filter { 100.0 + it * .5 in 99.0..100.5 })
    }

    @Test fun invalidEphemerisIsNotSilentlyInterpreted() {
        assertThrows(IllegalArgumentException::class.java) { transitEpochRange(10.0, 12.0, 0.0, 0.0) }
    }
}
