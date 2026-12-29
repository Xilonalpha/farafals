package com.synthesis

import com.synthesis.service.worker.CelestialSyncInfo
import com.synthesis.viewmodel.HomeViewModel
import org.junit.Assert.*
import org.junit.Test

class AstronomicalSyncWorkerTest {

    @Test
    fun testCelestialSyncInfoStateModel() {
        val now = System.currentTimeMillis()
        val infoOnline = CelestialSyncInfo(
            lastSyncMillis = now,
            lastHealthCheckMillis = now,
            lastDataSyncMillis = 0L,
            formattedLastSync = "Acum",
            gmstHours = 14.5,
            isOnline = true,
            onlineSourcesCount = 5,
            totalSourcesCount = 6
        )
        assertEquals("Acum", infoOnline.formattedLastSync)
        assertTrue(infoOnline.isOnline)
        assertEquals(5, infoOnline.onlineSourcesCount)
        assertEquals(6, infoOnline.totalSourcesCount)
        assertEquals(14.5, infoOnline.gmstHours, 1e-6)

        val defaultInfo = CelestialSyncInfo()
        assertEquals(0L, defaultInfo.lastSyncMillis)
        assertEquals("Nesincronizat", defaultInfo.formattedLastSync)
        assertFalse(defaultInfo.isOnline)
        assertTrue("Default GMST without computation must be NaN (SYN-325)", defaultInfo.gmstHours.isNaN())
    }

    @Test
    fun testGmstCalculationAgainstIndependentIau1982Benchmark() {
        // SYN-281 / SYN-324: Invoke REAL production HomeViewModel.computeCurrentGmstHours
        // Independent IAU 1982 benchmark at exact J2000.0 (2000-01-01 12:00:00 UT1, JD = 2451545.0):
        // GMST(J2000.0) = 280.46061837 deg = 18.6973745580 hours
        val j2000UtcMs = 946728000000L
        val gmstJ2000 = HomeViewModel.computeCurrentGmstHours(nowMillis = j2000UtcMs, dut1Seconds = 0.0)
        assertEquals("J2000.0 GMST must match IAU 1982 reference 18.69737456h", 18.697374558, gmstJ2000, 1e-5)

        // Advancing UT1 by +1.0 second advances GMST by 1.00273790935 sidereal seconds = 0.0002785383 hours
        val gmstPlus1s = HomeViewModel.computeCurrentGmstHours(nowMillis = j2000UtcMs, dut1Seconds = 1.0)
        assertEquals(1.0027379 / 3600.0, gmstPlus1s - gmstJ2000, 1e-7)

        // Exactly 1 sidereal day later (~86164.09053 s) wraps back to ~18.69737h within [0, 24)
        val oneSiderealDayMs = 86_164_091L
        val gmstNextSiderealDay = HomeViewModel.computeCurrentGmstHours(nowMillis = j2000UtcMs + oneSiderealDayMs)
        assertEquals("GMST after 1 sidereal day must repeat", gmstJ2000, gmstNextSiderealDay, 1e-4)
    }
}
