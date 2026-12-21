package com.synthesis.service

import com.synthesis.engine.exoplanet.TransitSkyRadarEngine
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class TransitAlertAstrometryTest {
    @Test fun timingAndAltitudeUseOneUnambiguousDirectionOverAnnualBaseline() {
        val radar = TransitSkyRadarEngine()
        val degreeCoordinates = requireNotNull(radar.parseTargetCoordinates("20.0", "-30.0"))
        assertEquals(20.0, degreeCoordinates.raDegrees, 0.0)
        assertEquals(degreeCoordinates, radar.parseTargetCoordinates("01:20:00", "-30:00:00"))
        assertNull(radar.parseTargetCoordinates("361", "-30"))
        val epoch = Instant.parse("2025-11-18T18:20:05Z").toEpochMilli()
        val reference = Instant.parse("2025-03-19T13:28:14Z").toEpochMilli()
        val eventBtjd = radar.computeTargetBtjd(epoch, degreeCoordinates)
        assertEquals(eventBtjd, radar.computeTargetBtjd(epoch, "01:20:00", "-30:00:00"), 0.0)
        val recovered = requireNotNull(TransitAlertPolicy.estimateEpochMillis(eventBtjd, reference) {
            radar.computeTargetBtjd(it, degreeCoordinates)
        })
        assertTrue(kotlin.math.abs(epoch - recovered) <= 1L)
    }
}
