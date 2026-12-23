package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class TessTemporalFrameTest {
    private val clock = mapOf("TIMESYS" to "TDB", "TIMEREF" to "SOLARSYSTEM",
        "BJDREFI" to "2457000", "BJDREFF" to "0", "TIMEUNIT" to "d", "TIMEPIXR" to "0.5")
    @Test fun midpointAndNoSecondBarycentricCorrection() {
        val input = clock + ("TIMECORR" to "0.005")
        assertEquals(1234.125, requireNotNull(tessLightCurveColumnClock(input, 1, "d")).btjd(1234.125), 0.0)
        assertEquals(1234.125, requireNotNull(tessLightCurveColumnClock(clock - "TIMEPIXR", 1, "d")).btjd(1234.125), 0.0)
    }
    @Test fun rejectExplicitNonMidpointOrInvalidSamplePosition() {
        for (invalid in listOf("0", "1", "0.3", "NaN", "nonsense")) {
            assertNull(tessLightCurveColumnClock(clock + ("TIMEPIXR" to invalid), 1, "d"))
        }
        assertNotNull(tessLightCurveColumnClock(clock + ("TIMEPIXR" to "5D-1"), 1, "d"))
    }
    @Test fun rejectTopocentricAndContradictoryOrTransformedColumn() {
        for ((key,value) in listOf("TRPOS1" to "TOPOCENTER", "TREFPOS" to "GEOCENTER", "TCTYP1" to "UTC", "JDREF" to "2457000", "MJDREF" to "57000", "TCRVL1" to "0")) {
            assertNull(tessLightCurveColumnClock(clock + (key to value), 1, "d"))
        }
        assertNull(tessLightCurveColumnClock(clock + ("TIMESYS" to "UTC"), 1, "d"))
    }
    @Test fun unitsAndOffsetAppliedExactlyOnce() {
        val seconds = clock + mapOf("TIMEUNIT" to "s", "TIMEZERO" to "43200")
        assertEquals(1.0, requireNotNull(tessLightCurveColumnClock(seconds, 1, "s")).btjd(43200.0), 1e-12)
        val split = clock + mapOf("BJDREFI" to "2454833", "BJDREFF" to "0.125")
        assertEquals(-2165.875, requireNotNull(tessLightCurveColumnClock(split, 1, "d")).btjd(1.0), 0.0)
        assertNull(tessLightCurveColumnClock(split, 1, "BTJD"))
    }
}
