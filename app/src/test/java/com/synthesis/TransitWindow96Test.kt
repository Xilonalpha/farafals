package com.synthesis

import com.synthesis.engine.xilon.XilonTransitDetector
import org.junit.Assert.*
import org.junit.Test

class TransitWindow96Test {
    @Test fun secondarySignificanceIsIndependentOfBinaryThreshold() {
        assertTrue(XilonTransitDetector.significantSecondary(5.0, 100.0))
        assertFalse(XilonTransitDetector.significantSecondary(4.5, 100.0))
        assertFalse(XilonTransitDetector.significantSecondary(Double.NaN, 2000.0))
        assertFalse(XilonTransitDetector.significantSecondary(8.0, Double.NaN))
    }

    @Test fun preservesShortFraction() {
        val f = XilonTransitDetector.durationFractionOfOrbit(11.1292466, 271.938639)
        assertEquals(11.1292466, f!! * 24 * 271.938639, 1e-10)
        assertNull(XilonTransitDetector.durationFractionOfOrbit(24.0, 1.0))
        assertNull(XilonTransitDetector.durationFractionOfOrbit(Double.NaN, 1.0))
        assertNull(XilonTransitDetector.durationFractionOfOrbit(1.0, 0.0))
    }
}
