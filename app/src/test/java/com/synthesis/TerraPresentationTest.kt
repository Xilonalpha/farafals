package com.synthesis

import com.synthesis.ui.components.terra.terraMeasurement
import com.synthesis.ui.components.terra.terraOriginLabel
import com.synthesis.ui.components.terra.terraProgress
import org.junit.Assert.*
import org.junit.Test

class TerraPresentationTest {
    @Test fun missingOrNonfiniteIsNotAValidZeroOrARoundedNumber() {
        for (invalid in listOf(null, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertEquals("N/A", terraMeasurement(invalid, 2, "Gt/an"))
        }
        assertEquals("0 km/s", terraMeasurement(0.0, unit = "km/s"))
        assertEquals("-92 Gt/an", terraMeasurement(-92.0, unit = "Gt/an"))
        assertEquals("109.33 m", terraMeasurement(109.326, 2, "m"))
    }

    @Test fun onlyFiniteFractionsAndVerifiedSourceKindsArePresentable() {
        assertNull(terraProgress(Float.NaN))
        assertNull(terraProgress(1.05f))
        assertNull(terraProgress(-0.2f))
        assertEquals(0.287f, requireNotNull(terraProgress(0.287f)), 0f)
        assertEquals("CACHE", terraOriginLabel("CACHE"))
        assertEquals("LITERATURĂ", terraOriginLabel("LITERATURE"))
        assertEquals("MODEL", terraOriginLabel("MODEL"))
        assertEquals("N/A", terraOriginLabel("UNAVAILABLE"))
        assertEquals("N/A", terraOriginLabel(null))
    }
}
