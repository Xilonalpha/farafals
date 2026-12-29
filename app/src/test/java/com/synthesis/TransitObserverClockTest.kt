package com.synthesis

import com.synthesis.engine.exoplanet.formatTransitObserverWindow
import com.synthesis.engine.exoplanet.invertTransitWindow
import com.synthesis.engine.exoplanet.parseObserverCoordinates
import com.synthesis.engine.exoplanet.parseObserverZone
import com.synthesis.engine.exoplanet.transitObserverZone
import com.synthesis.engine.exoplanet.RealTransitPlannerEngine
import com.synthesis.engine.astrometry.AstrometryEngine
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class TransitObserverClockTest {
    private fun epoch(s: String) = Instant.parse(s).toEpochMilli()

    @Test fun explicitFusIndependentOfPhoneAndBothDatesSurviveMidnight() {
        val old = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            val ingress = epoch("2027-01-15T20:00:00Z")
            val egress = epoch("2027-01-15T22:30:00Z")
            assertEquals("2027-01-15 21:00:00 +01:00 → 2027-01-15 23:30:00 +01:00 [Europe/Rome]",
                formatTransitObserverWindow(ingress, egress, ZoneId.of("Europe/Rome")))
            assertEquals("2027-01-15 22:00:00 +02:00 → 2027-01-16 00:30:00 +02:00 [Europe/Bucharest]",
                formatTransitObserverWindow(ingress, egress, transitObserverZone("București", 44.4268, 26.1025)))
            assertEquals("2027-01-15 20:00:00 Z → 2027-01-15 22:30:00 Z [UTC]",
                formatTransitObserverWindow(ingress, egress, transitObserverZone("GPS", 37.35, 13.95)))
        } finally {
            TimeZone.setDefault(old)
        }
    }

    @Test fun daylightSavingFoldDisambiguatesIdenticalLocalClocks() {
        val ingress = epoch("2026-10-25T00:30:00Z")
        val egress = epoch("2026-10-25T01:30:00Z")
        assertEquals("2026-10-25 02:30:00 +02:00 → 2026-10-25 02:30:00 +01:00 [Europe/Rome]",
            formatTransitObserverWindow(ingress, egress, ZoneId.of("Europe/Rome")))
    }

    @Test fun manualSiteInputIsBoundedAndFusNeverGuessedFromDevice() {
        assertEquals(37.35 to 13.95, parseObserverCoordinates("37,35", "13.95"))
        assertNull(parseObserverCoordinates("90.01", "0"))
        assertNull(parseObserverCoordinates("0", "180.01"))
        assertNull(parseObserverCoordinates("NaN", "14"))
        assertEquals("UTC", parseObserverZone("")?.id)
        assertEquals("Europe/Rome", parseObserverZone("Europe/Rome")?.id)
        assertNull(parseObserverZone("Rome"))
        assertNull(parseObserverZone("CST"))
        assertEquals("UTC", transitObserverZone("București", 37.35, 13.95).id)
    }

    @Test fun endpointsAndMidpointAreInvertedAtTheirOwnEpochs() {
        val astro = AstrometryEngine()
        val planner = RealTransitPlannerEngine(OkHttpClient(), astro)
        val ra = 156.74726
        val dec = -52.4678724
        val mid = astro.unixMsToBjdTdb(epoch("2026-03-19T13:28:14Z"), ra, dec)
        val half = 3.24 / 48 // Burt et al. TOI-1231 b catalogue duration, controlled epochs.
        val seen = mutableListOf<Double>()
        val window = requireNotNull(invertTransitWindow(mid, half) {
            seen += it
            planner.invertBjdTdbToJdUtc(it, ra, dec)
        })
        assertEquals(listOf(mid - half, mid, mid + half), seen)
        val utc = listOf(window.ingress, window.midpoint, window.egress)
        for ((target, jd) in seen.zip(utc)) {
            val ms = ((jd - 2440587.5) * 86400000).toLong()
            assertEquals(target, astro.unixMsToBjdTdb(ms, ra, dec), 0.002 / 86400)
        }
        assertTrue(kotlin.math.abs(window.ingress - (window.midpoint - half)) * 86400 > .01)
        assertNull(invertTransitWindow(mid, 0.0) { it })
        assertNull(invertTransitWindow(mid, half) { Double.NaN })
        assertNull(invertTransitWindow(mid, half) { -it })
    }
}
