package com.synthesis

import com.synthesis.domain.model.xilon.TargetStarCandidate
import org.junit.Assert.*
import org.junit.Test

class TargetStarCoordinateSemanticsTest {
    @Test fun missingCoordinatesAreNotTheCelestialOrigin() {
        val noPosition = TargetStarCandidate("1", "fixture", "", "N/A", "N/A", Double.NaN, "", "")
        assertNull(noPosition.raDeg)
        assertNull(noPosition.decDeg)
        assertFalse(noPosition.hasValidCoordinates)
        assertTrue(noPosition.copy(raDeg = 0.0, decDeg = 0.0).hasValidCoordinates)
        assertFalse(noPosition.copy(raDeg = 0.0).hasValidCoordinates)
        assertFalse(noPosition.copy(raDeg = 360.0, decDeg = 90.0).hasValidCoordinates)
        assertFalse(noPosition.copy(raDeg = 0.0, decDeg = Double.NaN).hasValidCoordinates)
    }
}
