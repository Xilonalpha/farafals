package com.synthesis.service

import org.junit.Assert.*
import org.junit.Test

class SkyHorizonsTest {
    private val epoch = 1797552000000L
    // Horizons 2026-12-18 00:00 UT. Geocentric quantities 2,20 vs
    // independent airless quantity 4 at 14 E, 37 N, 0 km.

    @Test fun body499() {
        val raw = "Target body name: Mars (499)                      {source: mar099}\nCenter body name: Earth (399)                     {source: DE441}\nCenter-site name: GEOCENTRIC\nDate_________JDUT, , ,R.A._(a-app), DEC_(a-app),             delta,     deldot,\n\$\$SOE\n2461392.500000000, , ,   160.04447,    11.44617,  1.02971010991563,-14.8055871,\n\$\$EOE"
        val p = requireNotNull(SkyPosition.parse(raw, 499, epoch))
        val (alt, az) = ArSkyTrackerService.computeHorizontalCoordinates(p.ra, p.dec, 37.0, 14.0, epoch)
        // 36 arcsec budget for geocentric parallax and mean vs apparent sidereal time.
        assertEquals(31.172963, alt, 0.01)
        assertEquals(99.526087, az, 0.01)
        assertFalse(p.current(epoch + 300001L))
        assertNull(SkyPosition.parse(raw, 599, epoch))
        assertNull(SkyPosition.parse(raw, 499, epoch + 60000))
        assertNull(SkyPosition.parse(raw.replace("GEOCENTRIC","OTHER"), 499, epoch))
        assertNull(SkyPosition.parse(raw.replace(p.ra.toString(), "NaN"), 499, epoch))
    }

    @Test fun body599() {
        val raw = "Target body name: Jupiter (599)                   {source: jup365_merged}\nCenter body name: Earth (399)                     {source: jup365_merged}\nCenter-site name: GEOCENTRIC\nDate_________JDUT, , ,R.A._(a-app), DEC_(a-app),             delta,     deldot,\n\$\$SOE\n2461392.500000000, , ,   149.50358,    13.33681,  4.78338177926413,-23.7891133,\n\$\$EOE"
        val p = requireNotNull(SkyPosition.parse(raw, 599, epoch))
        val (alt, az) = ArSkyTrackerService.computeHorizontalCoordinates(p.ra, p.dec, 37.0, 14.0, epoch)
        // 36 arcsec budget for geocentric parallax and mean vs apparent sidereal time.
        assertEquals(40.532733, alt, 0.01)
        assertEquals(105.326408, az, 0.01)
        assertFalse(p.current(epoch + 300001L))
        assertNull(SkyPosition.parse(raw, 499, epoch))
        assertNull(SkyPosition.parse(raw, 599, epoch + 60000))
        assertNull(SkyPosition.parse(raw.replace("GEOCENTRIC","OTHER"), 599, epoch))
        assertNull(SkyPosition.parse(raw.replace(p.ra.toString(), "NaN"), 599, epoch))
    }
}
