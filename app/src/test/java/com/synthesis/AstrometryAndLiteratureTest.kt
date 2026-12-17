package com.synthesis

import com.synthesis.engine.astrometry.AstrometryEngine
import org.junit.Assert.*
import org.junit.Test

class AstrometryAndLiteratureTest {

    private val astrometryEngine = AstrometryEngine()

    @Test
    fun testNorthCelestialPoleGalacticCoordinates() {
        // North Celestial Pole has RA = 0 deg, Dec = +90 deg
        // By IAU 1958 definition, Galactic latitude b = +27.12825 deg and longitude l = 122.93192 deg
        val galactic = astrometryEngine.equatorialToGalactic(raDeg = 0.0, decDeg = 90.0)

        assertEquals(27.128, galactic.bDeg, 0.05)
        assertEquals(122.932, galactic.lDeg, 0.05)
    }

    @Test
    fun testGalacticCenterCoordinates() {
        // Galactic Center (Sgr A*) is near RA = 266.4168 deg, Dec = -29.0078 deg
        val galactic = astrometryEngine.equatorialToGalactic(raDeg = 266.4168, decDeg = -29.0078)

        assertTrue("Galactic longitude should be near 0 or 360 deg (got ${galactic.lDeg})", galactic.lDeg < 1.0 || galactic.lDeg > 359.0)
        assertEquals(0.0, galactic.bDeg, 0.2)
    }

    @Test
    fun testSexagesimalFormatting() {
        val raStr = astrometryEngine.formatSexagesimalRa(180.0)
        assertTrue("180 deg RA must format as 12h 00m (got $raStr)", raStr.startsWith("12h 00m"))

        val decStr = astrometryEngine.formatSexagesimalDec(-45.5)
        assertTrue("-45.5 deg Dec must format as -45 deg 30' (got $decStr)", decStr.contains("-45° 30'"))
    }

    @Test
    fun testAstronomicalTimeBaselines() {
        // SYN-033 / SYN-282: Independent benchmark with explicit RA/Dec and tight tolerance
        // 2024-01-01 00:00:00 UTC = 1704067200000 ms => JD_UTC = 2460310.500000
        // TT - UTC = 37 leap seconds + 32.184s = 69.184s = +0.00080074 days => JD_TT = 2460310.500801
        val unixMs = 1704067200000L
        val jdUtc = 2460310.5
        val expectedJdTt = jdUtc + 69.184 / 86400.0

        // Target at Ecliptic Pole (RA=270, Dec=+66.56) has ~0 heliocentric light-travel time (perpendicular to Earth orbit)
        val bjdPole = astrometryEngine.unixMsToBjdTdb(unixMs, 270.0, 66.5607)
        assertEquals(
            "At North Ecliptic Pole, HJD/BJD_TDB must equal JD_TT within 10 seconds (~0.00012 d)",
            expectedJdTt,
            bjdPole,
            0.00015
        )

        // On Jan 1, Sun is near ecliptic longitude ~280 deg (RA ~ 281 deg, Dec ~ -23 deg):
        // Star in anti-solar direction (RA ~ 101 deg, Dec ~ +23 deg) receives light EARLIER at Earth than at Sun (+499s ≈ +0.00578 d)
        // Star in solar direction (RA ~ 281 deg, Dec ~ -23 deg) receives light LATER at Earth than at Sun (-499s ≈ -0.00578 d)
        val bjdAntiSolar = astrometryEngine.unixMsToBjdTdb(unixMs, 101.0, 23.0)
        val bjdSolar = astrometryEngine.unixMsToBjdTdb(unixMs, 281.0, -23.0)
        val deltaDays = bjdAntiSolar - bjdSolar
        assertTrue(
            "Anti-solar vs solar light-travel separation must be ~2 AU/c (~0.0113..0.0118 d, got $deltaDays)",
            deltaDays in 0.0110..0.0120
        )

        val dossier = astrometryEngine.buildAstrometricDossier("150428135", 97.0957, -65.5786, unixMs)
        assertEquals("BTJD must equal BJD - 2457000.0", dossier.bjdTdbCurrent - 2457000.0, dossier.btjdCurrent, 1e-6)
        assertTrue(dossier.hasValidCoordinates)
    }

    @Test
    fun testAstrometricDossierUrlsAndCanonicalResolution() {
        val dossier = astrometryEngine.buildAstrometricDossier("25155310", null, null)
        assertTrue("Known TIC 25155310 must resolve canonical coordinates", dossier.hasValidCoordinates)
        assertEquals(63.3747, dossier.raDeg, 0.001)
        assertEquals(-69.2266, dossier.decDeg, 0.001)

        assertTrue(dossier.nasaAdsUrl.contains("ui.adsabs.harvard.edu"))
        assertTrue(dossier.nasaAdsUrl.contains("25155310"))
        assertTrue(dossier.arxivUrl.contains("arxiv.org/search"))
        assertTrue(dossier.simbadUrl.contains("simbad.cds.unistra.fr") || dossier.simbadUrl.contains("simbad.u-strasbg.fr"))
        assertTrue(dossier.exofopUrl.contains("exofop.ipac.caltech.edu/tess/target.php?id=25155310"))
    }

    @Test
    fun testUnknownTicWithoutCoordsReturnsNullAndMarksInvalid() {
        val unknown = astrometryEngine.resolveCanonicalIcrsCoordinatesOrNull("999888777", null, null)
        assertNull("Unknown TIC with no coordinates must not fabricate RA/Dec", unknown)

        val dossier = astrometryEngine.buildAstrometricDossier("999888777", null, null)
        assertFalse("Dossier without coordinates must flag hasValidCoordinates = false", dossier.hasValidCoordinates)
        assertEquals("N/A", dossier.formattedRaSexagesimal)
        assertEquals("N/A", dossier.formattedDecSexagesimal)
    }
}
