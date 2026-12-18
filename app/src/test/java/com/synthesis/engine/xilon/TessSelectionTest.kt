package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class TessSelectionTest {
    @Test fun spocCadence() {
        // mast:TESS/product/tess2018206045859-s0001-0000000029781101-0120-s_lc.fits
        // SHA256 8b5c86e6e636a778f08e548317b63d2113040997953f2f540024ec4077b837f0
        val seconds = tessCadenceSeconds("0.001388888888888889", 1.0)
        assertTrue(matchesTessCadence(seconds, 120))
        assertFalse(matchesTessCadence(seconds, 20))
        assertFalse(matchesTessCadence(null, 120))
        assertNull(tessCadenceSeconds("NaN", 1.0))
        assertTrue(matchesTessCadence(tessCadenceSeconds("1.2D2", 1.0/86400), 120))
    }

    @Test fun spocLongComment() {
        val card = "TUNIT1  = 'BJD - 2457000, days&' / column units: Barycenter corrected TESS Julia"
        val more = "CONTINUE  '' /n Date (BTJD)".padEnd(80).toByteArray()
        assertEquals("BJD - 2457000, days", tessCardValue(card, more, 0))
        assertTrue(tessCardValue(card, more, 1).endsWith("&"))
        assertTrue(tessCardValue(card, "CONTINUE  'other'".padEnd(80).toByteArray(), 0).endsWith("&"))
    }

    @Test fun multiPlanetIdentity() {
        // TOI-700 b and c. The same TIC must not authorize cross-event vetting.
        assertFalse(sameVettingPeriod(9.97722, 16.0511039))
        assertTrue(sameVettingPeriod(16.051, 16.0511039))
        assertFalse(sameVettingPeriod(Double.NaN, 16.0511039))
    }

    @Test fun sectorLabels() {
        assertEquals(9, singleTessSector("s0009-s0009"))
        assertEquals(1..96, tessSectorRange("s0001-s0096"))
        assertNull(tessSectorRange("s0009-s0001"))
        assertNull(tessSectorRange("s0000-s0001"))
        for (s in listOf("1", "S0001", "Sector 1")) assertEquals(1, singleTessSector(s))
        for (s in listOf("S1-S2", "Sector 1 / 2", "Sector 1 (est. geometric)", "0"))
            assertNull(singleTessSector(s))
    }
}
