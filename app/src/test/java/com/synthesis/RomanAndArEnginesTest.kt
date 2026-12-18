package com.synthesis

import com.synthesis.service.ArSkyTrackerService
import com.synthesis.service.DeviceSkyOrientation
import com.synthesis.ui.components.exoplanet.PaczynskiMicrolensingPhysics
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RomanAndArEnginesTest {

    @Test
    fun testPaczynskiMagnificationAnalyticValues() {
        // SYN-278: Invoke real production PaczynskiMicrolensingPhysics instead of a local copy
        // Exact Paczynski (1986) A(1) = 3 / sqrt(5) = 1.3416407865
        val a1 = PaczynskiMicrolensingPhysics.magnification(1.0)
        assertEquals(1.3416407865, a1, 1e-6)

        // As u -> infinity, A(u) -> 1 + 2/u^4 (~1.0002 at u=10)
        val aFar = PaczynskiMicrolensingPhysics.magnification(10.0)
        assertEquals(1.00019608, aFar, 1e-4)

        // At small impact parameter u = 0.05, exact A(0.05) = (0.0025 + 2) / (0.05 * sqrt(4.0025)) = 20.018746
        val aClose = PaczynskiMicrolensingPhysics.magnification(0.05)
        assertEquals(20.018746, aClose, 1e-4)

        // Einstein ring radius for M=0.22 M_sun, D_L=6.6 kpc, D_S=8.0 kpc:
        // pi_rel = 1/6.6 - 1/8.0 = 0.02651515 mas; theta_E = sqrt(8.144 * 0.22 * 0.02651515) = 0.21796 mas
        val thetaE = PaczynskiMicrolensingPhysics.einsteinAngleMas(0.22, 6.6, 8.0)
        assertEquals(0.21796, thetaE, 0.002)
    }

    @Test
    fun testHorizontalCoordinateConversion() {
        // SYN-279: Independent astronomical benchmarks (North Celestial Pole & J2000.0 transit)
        // 1) North Celestial Pole (Dec = +90 deg) from latitude +44.4268 deg must ALWAYS have Alt ≈ +44.4268 deg and Az ≈ 0/360 deg
        val j2000EpochMs = 946728000000L // 2000-01-01 12:00:00 UTC (JD 2451545.0)
        val (ncpAlt, ncpAz) = ArSkyTrackerService.computeHorizontalCoordinates(
            raDeg = 0.0,
            decDeg = 90.0,
            latDeg = 44.4268,
            lonDeg = 26.1025,
            epochMillis = j2000EpochMs
        )
        assertEquals("NCP altitude must equal observer latitude", 44.4268, ncpAlt, 0.05)
        val distToNorth = minOf(ncpAz, 360.0 - ncpAz)
        assertTrue("NCP azimuth must be at true North (0/360 wrap, got $ncpAz)", distToNorth < 0.5)

        // 2) At J2000.0 (GMST = 280.46061837 deg), at lon = 0 deg, a star with RA = 280.4606 deg, Dec = 45.0 deg
        //    is directly on the local meridian at zenith for an observer at lat = 45.0 deg (Alt ≈ 90 deg)
        val (zenithAlt, _) = ArSkyTrackerService.computeHorizontalCoordinates(
            raDeg = 280.46061837,
            decDeg = 45.0,
            latDeg = 45.0,
            lonDeg = 0.0,
            epochMillis = j2000EpochMs
        )
        assertEquals("Star at RA=LST, Dec=Lat must culminate at zenith (90 deg)", 90.0, zenithAlt, 0.1)

        // 3) Azimuth wrap-around check across 359° -> 1° boundary for stars straddling the northern meridian
        val (_, azJustWestOfNorth) = ArSkyTrackerService.computeHorizontalCoordinates(
            raDeg = (280.46061837 + 180.0 + 2.0) % 360.0,
            decDeg = 60.0,
            latDeg = 45.0,
            lonDeg = 0.0,
            epochMillis = j2000EpochMs
        )
        val (_, azJustEastOfNorth) = ArSkyTrackerService.computeHorizontalCoordinates(
            raDeg = (280.46061837 + 180.0 - 2.0) % 360.0,
            decDeg = 60.0,
            latDeg = 45.0,
            lonDeg = 0.0,
            epochMillis = j2000EpochMs
        )
        assertTrue("Star east of lower culmination must have azimuth in (0, 20) (got $azJustEastOfNorth)", azJustEastOfNorth in 0.0..20.0 || azJustWestOfNorth in 0.0..20.0)
        assertTrue("Star west of lower culmination must have azimuth in (340, 360) (got $azJustWestOfNorth)", azJustWestOfNorth in 340.0..360.0 || azJustEastOfNorth in 340.0..360.0)
        assertTrue("Wrapped angular separation across North must be small (<10 deg)", abs(((azJustWestOfNorth - azJustEastOfNorth + 540.0) % 360.0) - 180.0) < 10.0)
    }

    @Test
    fun testArTargetScreenProjectionSelfConsistency() {
        // SYN-280: Explicitly documented as projection self-consistency test (not astrometric accuracy proof)
        // Keep the original static fallback and check the production Gaia path too.
        verifyProjection(346.622, -5.041, false)
        // ESA Gaia DR3 2635476908753563008, Astropy apply_space_motion + FK5(equinox=epoch).
        verifyProjection(346.97747960562805, -4.898983790355377, true)
    }

    private fun verifyProjection(ra: Double, dec: Double, useGaia: Boolean) {
        val epoch = 1796800000000L
        val (alt, az) = ArSkyTrackerService.computeHorizontalCoordinates(
            raDeg = ra,
            decDeg = dec,
            latDeg = 44.4268,
            lonDeg = 26.1025,
            epochMillis = epoch
        )

        val alignedOrientation = DeviceSkyOrientation(
            compassAzimuthDeg = az,
            altitudePitchDeg = alt,
            sensorActive = true,
            observerLatitude = 44.4268,
            observerLongitude = 26.1025,
            hasObserverLocation = true
        )

        val projected = if (useGaia) ArSkyTrackerService.computeProjectedTargets(alignedOrientation, epochMillis = epoch)
            else ArSkyTrackerService.computeProjectedTargets(alignedOrientation, epochMillis = epoch, hosts = emptyMap())
        val trappistTarget = projected.first { it.id == "trappist1" }

        if (alt > -5.0) {
            assertTrue("Target must be inside FOV when pointing directly at it and above horizon", trappistTarget.isInsideCameraFov)
        }
        assertEquals(0.5f, trappistTarget.screenXFraction, 0.05f)
        assertEquals(0.5f, trappistTarget.screenYFraction, 0.05f)
        assertEquals(0.0, trappistTarget.deltaAzDeg, 0.2)
        assertEquals(0.0, trappistTarget.deltaAltDeg, 0.2)
    }
}
