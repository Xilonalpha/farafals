package com.synthesis.service

import com.synthesis.engine.exoplanet.TransitSkyRadarEngine
import org.junit.Assert.*
import org.junit.Test

class TransitRadarTimeIntegrityTest {
    private val engine = TransitSkyRadarEngine()

    private fun target(now: Double? = 2000.0, epoch: Double? = 2000.0, duration: Double = 2.0) =
        engine.computeNextTransit("fixture", "1", "fixture", "missing", "unknown", null, 2.0,
            duration, epoch, null, now)

    @Test fun noCrossScaleClockFallback() {
        for (now in listOf(null, Double.NaN, Double.POSITIVE_INFINITY)) {
            val result = target(now)
            assertEquals("UNAVAILABLE", result.timeScale)
            assertNull(result.nextTransitEpochBtjd)
            assertNull(result.hoursUntilIngress)
            assertFalse(result.isInProgress)
        }
    }

    @Test fun badDurationsAndUnknownEphemerisDoNotAcquireZeroValues() {
        for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, -2.0, 0.0, 48.0, 52.0)) {
            val result = target(duration = value)
            assertNull(result.transitDurationHours)
            assertNull(result.nextTransitEpochBtjd)
            assertNull(result.hoursUntilIngress)
            assertFalse(result.isInProgress)
        }
        assertNull(target(epoch = null).nextTransitEpochBtjd)
        assertNull(target(epoch = null).hoursUntilIngress)
    }

    @Test fun separatesIngressEgressAndNextOrbitOnSameScale() {
        val ingress = 2000.0 - 1.0 / 24
        val egress = 2000.0 + 1.0 / 24
        assertTrue(target(ingress).isInProgress)
        assertTrue(target(egress).isInProgress)
        assertEquals(0.0, requireNotNull(target().hoursUntilIngress), 0.0)
        val before = target(ingress - 1.0 / 24)
        assertEquals(2000.0, requireNotNull(before.nextTransitEpochBtjd), 0.0)
        assertEquals(1.0, requireNotNull(before.hoursUntilIngress), 1e-10)
        val after = target(egress + 1.0 / 24)
        assertFalse(after.isInProgress)
        assertEquals(2002.0, requireNotNull(after.nextTransitEpochBtjd), 0.0)
    }

    @Test fun refusesCoordinateFragmentsAndRespectsPublishedCoordinateUnits() {
        assertNull(engine.parseTargetCoordinates("TIC 06:28:23", "-65:34:46"))
        assertNull(engine.parseTargetCoordinates("06h 28m 23s", "pixel -65° 34′ 46″"))
        assertNull(engine.parseTargetCoordinates("06:28 23", "-65:34:46"))
        assertNull(engine.parseTargetCoordinates("06.1:28:23", "-65:34:46"))
        assertNull(engine.parseTargetCoordinates("24:00:01", "-65:34:46"))
        assertNull(engine.parseTargetCoordinates("6:28:23", "-90:00:01"))
        assertNull(engine.parseTargetCoordinates("6:60:00", "-65:34:46"))
        assertEquals(0.0, requireNotNull(engine.parseTargetCoordinates("24:00:00", "-90:00:00")).raDegrees, 0.0)
        assertEquals(-0.5, requireNotNull(engine.parseTargetCoordinates("06h 28m 23s", "-00° 30′ 00″")).decDegrees, 0.0)
        assertEquals(-81.680597, requireNotNull(engine.parseTargetCoordinates("243.7134590", "-81.6805970")).decDegrees, 0.0)
        val published = requireNotNull(engine.parseTargetCoordinates("97.0957165", "-65.5786149"))
        assertEquals(6.473047766666667, published.raDegrees / 15.0, 1e-13)
    }
}
