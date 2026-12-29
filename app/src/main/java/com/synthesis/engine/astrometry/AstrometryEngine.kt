package com.synthesis.engine.astrometry

import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

@Singleton
class AstrometryEngine @Inject constructor() {

    companion object {
        // TT - TAI exact international atomic offset (seconds)
        private const val TT_MINUS_TAI_SECONDS = 32.184
        // IERS UTC leap-second step table: (effective UTC epoch millis -> TAI - UTC integer seconds)
        private val IERS_LEAP_SECONDS_TABLE: List<Pair<Long, Int>> = listOf(
            63_072_000_000L to 10,    // 1972-01-01
            78_796_800_000L to 11,    // 1972-07-01
            94_694_400_000L to 12,    // 1973-01-01
            126_230_400_000L to 13,   // 1974-01-01
            157_766_400_000L to 14,   // 1975-01-01
            189_302_400_000L to 15,   // 1976-01-01
            220_924_800_000L to 16,   // 1977-01-01
            252_460_800_000L to 17,   // 1978-01-01
            283_996_800_000L to 18,   // 1979-01-01
            315_532_800_000L to 19,   // 1980-01-01
            362_793_600_000L to 20,   // 1981-07-01
            394_329_600_000L to 21,   // 1982-07-01
            425_865_600_000L to 22,   // 1983-07-01
            489_024_000_000L to 23,   // 1985-07-01
            567_993_600_000L to 24,   // 1988-01-01
            631_152_000_000L to 25,   // 1990-01-01
            662_688_000_000L to 26,   // 1991-01-01
            709_948_800_000L to 27,   // 1992-07-01
            741_484_800_000L to 28,   // 1993-07-01
            773_020_800_000L to 29,   // 1994-07-01
            820_454_400_000L to 30,   // 1996-01-01
            867_715_200_000L to 31,   // 1997-07-01
            915_148_800_000L to 32,   // 1999-01-01
            1_136_073_600_000L to 33, // 2006-01-01
            1_230_768_000_000L to 34, // 2009-01-01
            1_341_100_800_000L to 35, // 2012-07-01
            1_435_708_800_000L to 36, // 2015-07-01
            1_483_228_800_000L to 37  // 2017-01-01
        )
        // Light-travel time for 1 AU (seconds)
        private const val AU_LIGHT_TIME_SECONDS = 499.004783836
        private const val SECONDS_PER_DAY = 86400.0
        private const val BTJD_OFFSET = 2457000.0
        private const val J2000_OBLIQUITY_DEG = 23.4392911

        /**
         * SYN-032: Static local TIC coordinate snapshot (NEVER labeled as live MAST/Gaia query).
         * Every entry declares its catalog source, available epoch information, and whether it was externally
         * cross-verified against published literature/SIMBAD/ExoFOP coordinates.
         */
        val LOCAL_TIC_COORDINATE_SNAPSHOT: Map<String, LocalTicCoordinateEntry> = listOf(
            LocalTicCoordinateEntry("25155310", "WASP-126", 63.374706, -69.2265926, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP pscomppars • TIC 25155310", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("388104525", "WASP-119", 55.9336392, -65.19378, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP pscomppars • TIC 388104525", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("141913165", "TIC 141913165 (2MASS J06190025-7258472)", 94.7510454169509, -72.9797696655108, catalogVersion = "TIC v8.2", epoch = "ExoFOP (epoch unspecified)", source = "ExoFOP-TESS target.php • TIC 141913165", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("142087638", "TOI-2404", 98.442149, -74.190098, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 142087638", verifiedDateIso = "2026-12-17", isExternallyVerified = true),

            LocalTicCoordinateEntry("110996418", "TOI-5171", 188.696788, -10.31971, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 110996418", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("192790476", "TOI-2459", 82.143332, -39.373046, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 192790476", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("100100827", "WASP-18", 24.3544618, -45.6777937, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP pscomppars • TIC 100100827", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("260128333", "TOI-1338", 92.133096, -59.540985, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 260128333", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("410214986", "DS Tuc A", 354.9154673, -69.196043, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP pscomppars • TIC 410214986", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("103633434", "TOI-1235", 152.218255, 69.27662, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 103633434", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("166184428", "TOI-4336", 206.107013, -40.337351, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 166184428", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("167418703", "TIC 167418703", 99.7614766716616, -67.9711819125193, catalogVersion = "TIC v8.2", epoch = "ExoFOP (epoch unspecified)", source = "ExoFOP-TESS target.php • TIC 167418703", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("150428135", "TOI-700", 97.0957165, -65.5786149, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP pscomppars • TIC 150428135", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("27491137", "TOI-2076", 217.392016, 39.790399, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 27491137", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("307958020", "TOI-4633", 256.843102, 62.475548, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 307958020", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("384159646", "TOI-1895", 243.713459, -81.680597, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP toi • TIC 384159646", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
            LocalTicCoordinateEntry("283722336", "HD 219134", 348.3372026, 57.1696255, catalogVersion = "NASA Exoplanet Archive", source = "NASA TAP pscomppars • TIC 283722336", verifiedDateIso = "2026-12-17", isExternallyVerified = true),
        ).associateBy { it.ticId }
    }

    data class EclipticCoords(
        val lambdaDeg: Double,
        val betaDeg: Double
    )

    data class GalacticCoordinates(
        val lDeg: Double,
        val bDeg: Double,
        val lFormatted: String = String.format(Locale.US, "%.2f°", lDeg),
        val bFormatted: String = String.format(Locale.US, "%.2f°", bDeg)
    )

    data class AstrometricTargetDossier(
        val ticId: String = "",
        val raDeg: Double,
        val decDeg: Double,
        val galacticLongitudeDeg: Double = 0.0,
        val galacticLatitudeDeg: Double = 0.0,
        val constellation: String = "",
        val bjdTdbOffsetDays: Double = 0.0,
        val formattedRaSexagesimal: String = "",
        val formattedDecSexagesimal: String = "",
        val galactic: GalacticCoordinates = GalacticCoordinates(galacticLongitudeDeg, galacticLatitudeDeg),
        val bjdTdbCurrent: Double = 0.0,
        val btjdCurrent: Double = 0.0,
        val nasaAdsUrl: String = "https://ui.adsabs.harvard.edu",
        val arxivUrl: String = "https://arxiv.org",
        val simbadUrl: String = "https://simbad.u-strasbg.fr/simbad/",
        val exofopUrl: String = "https://exofop.ipac.caltech.edu/tess/",
        val mastPortalUrl: String = "https://mast.stsci.edu/portal/Mashup/Clients/Mast/Portal.html",
        val vizierUrl: String = "https://vizier.cds.unistra.fr/viz-bin/VizieR",
        val aladinUrl: String = "https://aladin.cds.unistra.fr/AladinLite/",
        val nasaArchiveUrl: String = "https://exoplanetarchive.ipac.caltech.edu/",
        val hasValidCoordinates: Boolean = true,
        val constellationIsApproximate: Boolean = true,
        val constellationMethodNote: String = "Regiune aproximativă după centrul cel mai apropiat (nu poligoanele oficiale de frontieră IAU).",
        val timeScale: String = "HJD_TDB_APPROX"
    )

    /**
     * Validates finite ICRS coordinates in physical bounds: RA ∈ [0°, 360°], Dec ∈ [-90°, +90°].
     * (0.0, 0.0) is physically valid (Vernal Equinox); missing coordinates must be represented as null.
     */
    fun hasValidIcrsCoordinates(raDeg: Double?, decDeg: Double?): Boolean {
        return raDeg != null && decDeg != null &&
            raDeg.isFinite() && decDeg.isFinite() &&
            raDeg in 0.0..360.0 && decDeg in -90.0..90.0
    }

    data class LocalTicCoordinateEntry(
        val ticId: String,
        val canonicalName: String,
        val raDeg: Double,
        val decDeg: Double,
        val catalogVersion: String = "TIC v8.2 / Gaia DR3",
        val epoch: String = "J2000.0 (ICRS)",
        val source: String,
        val verifiedDateIso: String = "2026-12-16",
        val isExternallyVerified: Boolean,
        val isLiveQuery: Boolean = false
    )

    fun getLocalTicSnapshotEntry(ticId: String): LocalTicCoordinateEntry? {
        val cleanTic = ticId.replace("TIC", "", ignoreCase = true).trim()
        return LOCAL_TIC_COORDINATE_SNAPSHOT[cleanTic]
    }

    fun resolveCanonicalIcrsCoordinatesOrNull(
        ticId: String,
        fallbackRa: Double? = null,
        fallbackDec: Double? = null
    ): Pair<Double, Double>? {
        if (hasValidIcrsCoordinates(fallbackRa, fallbackDec)) {
            return Pair(fallbackRa!!, fallbackDec!!)
        }
        val entry = getLocalTicSnapshotEntry(ticId) ?: return null
        return Pair(entry.raDeg, entry.decDeg)
    }

    fun buildAstrometricDossier(
        ticId: String,
        raDeg: Double?,
        decDeg: Double?,
        epochMillis: Long = System.currentTimeMillis()
    ): AstrometricTargetDossier {
        val resolved = resolveCanonicalIcrsCoordinatesOrNull(ticId, raDeg, decDeg)
        val jdUtc = 2440587.5 + (epochMillis / 86400000.0)
        val cleanTic = ticId.replace("TIC", "", ignoreCase = true).trim()

        if (resolved == null) {
            val encodedQuery = try {
                URLEncoder.encode(if (cleanTic.isNotEmpty()) "TIC $cleanTic" else "", "UTF-8")
            } catch (_: Exception) {
                cleanTic
            }
            return AstrometricTargetDossier(
                ticId = ticId,
                raDeg = 0.0,
                decDeg = 0.0,
                galacticLongitudeDeg = 0.0,
                galacticLatitudeDeg = 0.0,
                constellation = "Necunoscută (fără RA/Dec)",
                bjdTdbOffsetDays = Double.NaN,
                formattedRaSexagesimal = "N/A",
                formattedDecSexagesimal = "N/A",
                galactic = GalacticCoordinates(0.0, 0.0),
                bjdTdbCurrent = Double.NaN,
                btjdCurrent = Double.NaN,
                nasaAdsUrl = "https://ui.adsabs.harvard.edu/search/q=$encodedQuery",
                arxivUrl = "https://arxiv.org/search/?query=$encodedQuery&searchtype=all",
                simbadUrl = "https://simbad.cds.unistra.fr/simbad/sim-id?Ident=$encodedQuery",
                exofopUrl = if (cleanTic.isNotEmpty()) "https://exofop.ipac.caltech.edu/tess/target.php?id=$cleanTic" else "https://exofop.ipac.caltech.edu/tess/",
                mastPortalUrl = "https://mast.stsci.edu/portal/Mashup/Clients/Mast/Portal.html?searchQuery=$encodedQuery",
                vizierUrl = "https://vizier.cds.unistra.fr/viz-bin/VizieR?-source=&-c=$encodedQuery",
                aladinUrl = "https://aladin.cds.unistra.fr/AladinLite/?target=$encodedQuery",
                nasaArchiveUrl = "https://exoplanetarchive.ipac.caltech.edu/overview/$encodedQuery",
                hasValidCoordinates = false,
                timeScale = "UNAVAILABLE_NO_ICRS_COORDS"
            )
        }

        val (ra, dec) = resolved
        val galactic = equatorialToGalactic(ra, dec)
        val constellation = getConstellationName(ra, dec)

        val bjdTdb = unixMsToBjdTdb(epochMillis, ra, dec)
        val btjd = bjdTdb - BTJD_OFFSET
        val bjdOffsetDays = bjdTdb - jdUtc

        val encodedQuery = try {
            URLEncoder.encode(if (cleanTic.isNotEmpty()) "TIC $cleanTic" else String.format(Locale.US, "%.4f %.4f", ra, dec), "UTF-8")
        } catch (_: Exception) {
            cleanTic
        }

        val coordQuery = try {
            URLEncoder.encode(String.format(Locale.US, "%.6f %.6f", ra, dec), "UTF-8")
        } catch (_: Exception) {
            encodedQuery
        }

        return AstrometricTargetDossier(
            ticId = ticId,
            raDeg = ra,
            decDeg = dec,
            galacticLongitudeDeg = galactic.lDeg,
            galacticLatitudeDeg = galactic.bDeg,
            constellation = constellation,
            bjdTdbOffsetDays = bjdOffsetDays,
            formattedRaSexagesimal = formatSexagesimalRa(ra),
            formattedDecSexagesimal = formatSexagesimalDec(dec),
            galactic = galactic,
            bjdTdbCurrent = bjdTdb,
            btjdCurrent = btjd,
            nasaAdsUrl = "https://ui.adsabs.harvard.edu/search/q=$encodedQuery",
            arxivUrl = "https://arxiv.org/search/?query=$encodedQuery&searchtype=all",
            simbadUrl = "https://simbad.cds.unistra.fr/simbad/sim-id?Ident=$encodedQuery",
            exofopUrl = if (cleanTic.isNotEmpty()) "https://exofop.ipac.caltech.edu/tess/target.php?id=$cleanTic" else "https://exofop.ipac.caltech.edu/tess/",
            mastPortalUrl = "https://mast.stsci.edu/portal/Mashup/Clients/Mast/Portal.html?searchQuery=$coordQuery",
            vizierUrl = "https://vizier.cds.unistra.fr/viz-bin/VizieR?-c=$coordQuery&-c.rs=15",
            aladinUrl = "https://aladin.cds.unistra.fr/AladinLite/?target=$coordQuery&fov=0.15",
            nasaArchiveUrl = "https://exoplanetarchive.ipac.caltech.edu/overview/$encodedQuery",
            hasValidCoordinates = true
        )
    }

    /**
     * Pole-safe Equatorial (ICRS/J2000) to Ecliptic coordinate conversion.
     * Avoids tan(dec) singularity near the celestial poles (dec = +/-90 deg).
     */
    fun equatorialToEcliptic(raDeg: Double, decDeg: Double): EclipticCoords {
        require(hasValidIcrsCoordinates(raDeg, decDeg)) { "Invalid ICRS coordinates" }
        val raRad = Math.toRadians(raDeg)
        val decRad = Math.toRadians(decDeg)
        val epsRad = Math.toRadians(J2000_OBLIQUITY_DEG)

        val sinDec = sin(decRad)
        val cosDec = cos(decRad)
        val sinRa = sin(raRad)
        val cosRa = cos(raRad)

        val sinBeta = sinDec * cos(epsRad) - cosDec * sin(epsRad) * sinRa
        val betaRad = asin(sinBeta.coerceIn(-1.0, 1.0))

        // Multiply numerator and denominator of (sinRa*cosEps + tanDec*sinEps) / cosRa by cosDec >= 0
        val y = sinRa * cos(epsRad) * cosDec + sinDec * sin(epsRad)
        val x = cosRa * cosDec
        val lambdaRad = atan2(y, x)
        var lambdaDeg = Math.toDegrees(lambdaRad) % 360.0
        if (lambdaDeg < 0.0) lambdaDeg += 360.0

        return EclipticCoords(lambdaDeg = lambdaDeg, betaDeg = Math.toDegrees(betaRad))
    }

    /**
     * Inverse Ecliptic (lambda, beta) to Equatorial (RA, Dec) conversion (J2000).
     */
    fun eclipticToEquatorial(lambdaDeg: Double, betaDeg: Double): Pair<Double, Double> {
        require(lambdaDeg.isFinite() && betaDeg.isFinite() && betaDeg in -90.0..90.0) { "Invalid ecliptic coordinates" }
        val lamRad = Math.toRadians(lambdaDeg)
        val betaRad = Math.toRadians(betaDeg)
        val epsRad = Math.toRadians(J2000_OBLIQUITY_DEG)

        val sinDec = sin(betaRad) * cos(epsRad) + cos(betaRad) * sin(epsRad) * sin(lamRad)
        val decDeg = Math.toDegrees(asin(sinDec.coerceIn(-1.0, 1.0)))

        val y = sin(lamRad) * cos(epsRad) * cos(betaRad) - sin(betaRad) * sin(epsRad)
        val x = cos(lamRad) * cos(betaRad)
        var raDeg = Math.toDegrees(atan2(y, x)) % 360.0
        if (raDeg < 0.0) raDeg += 360.0

        return Pair(raDeg, decDeg)
    }

    fun equatorialToGalactic(raDeg: Double, decDeg: Double): GalacticCoordinates {
        require(hasValidIcrsCoordinates(raDeg, decDeg)) { "Invalid ICRS coordinates" }
        val raRad = Math.toRadians(raDeg)
        val decRad = Math.toRadians(decDeg)
        val raNGPRad = Math.toRadians(192.85948)
        val decNGPRad = Math.toRadians(27.12825)
        val lNCPRad = Math.toRadians(122.93192)

        val sinDec = sin(decRad)
        val cosDec = cos(decRad)
        val sinDecNGP = sin(decNGPRad)
        val cosDecNGP = cos(decNGPRad)

        val sinB = sinDec * sinDecNGP + cosDec * cosDecNGP * cos(raRad - raNGPRad)
        val bRad = asin(sinB.coerceIn(-1.0, 1.0))

        val y = cosDec * sin(raRad - raNGPRad)
        val x = sinDec * cosDecNGP - cosDec * sinDecNGP * cos(raRad - raNGPRad)

        val lRad = lNCPRad - atan2(y, x)
        var lDeg = Math.toDegrees(lRad) % 360.0
        if (lDeg < 0.0) lDeg += 360.0

        val bDeg = Math.toDegrees(bRad)
        return GalacticCoordinates(
            lDeg = lDeg,
            bDeg = bDeg,
            lFormatted = String.format(Locale.US, "%.2f°", lDeg),
            bFormatted = String.format(Locale.US, "%.2f°", bDeg)
        )
    }

    fun formatSexagesimalRa(raDeg: Double): String {
        if (!raDeg.isFinite()) return "N/A (Invalid RA)"
        val normRa = ((raDeg % 360.0) + 360.0) % 360.0
        val totalCentisec = ((normRa / 15.0) * 360000.0).roundToInt() % 8_640_000
        val h = totalCentisec / 360_000
        val remAfterH = totalCentisec % 360_000
        val m = remAfterH / 6_000
        val s = (remAfterH % 6_000) / 100.0
        return String.format(Locale.US, "%02dh %02dm %05.2fs", h, m, s)
    }

    fun formatSexagesimalDec(decDeg: Double): String {
        if (!decDeg.isFinite() || decDeg < -90.0 || decDeg > 90.0) {
            return "N/A (Invalid Dec)"
        }
        val sign = if (decDeg >= 0) "+" else "-"
        val absDec = abs(decDeg)
        val totalDecisec = (absDec * 36_000.0).roundToInt().coerceAtMost(90 * 36_000)
        val d = totalDecisec / 36_000
        val remAfterD = totalDecisec % 36_000
        val m = remAfterD / 600
        val s = (remAfterD % 600) / 10.0
        return String.format(Locale.US, "%s%02d° %02d' %04.1f\"", sign, d, m, s)
    }

    /**
     * Returns TT - UTC offset in seconds for a given UTC Unix timestamp using the IERS leap-second table
     * (32.184 s + TAI - UTC). Epochs prior to 1972-01-01 are unsupported by this step table.
     */
    fun ttMinusUtcSeconds(unixMs: Long): Double {
        require(unixMs >= IERS_LEAP_SECONDS_TABLE.first().first) { "UTC epoch before supported leap-second table (1972)" }
        var taiMinusUtc = 10
        for ((effectiveMs, leapSec) in IERS_LEAP_SECONDS_TABLE) {
            if (unixMs >= effectiveMs) {
                taiMinusUtc = leapSec
            } else {
                break
            }
        }
        return taiMinusUtc.toDouble() + TT_MINUS_TAI_SECONDS
    }

    /**
     * Converts Unix epoch milliseconds to approximate heliocentric-Roemer time on the TDB scale (not a validated barycentric ephemeris) using epoch-dependent UTC->TT IERS leap seconds, Fairhead & Bretagnon (1990)
     * TDB-TT periodic term (~1.66 ms), and Roemer light-time delay for explicit ICRS (raDeg, decDeg).
     * Requires valid finite ICRS coordinates (never silently defaults to RA=0, Dec=0).
     */
    fun unixMsToBjdTdb(
        unixMs: Long,
        raDeg: Double,
        decDeg: Double
    ): Double {
        require(hasValidIcrsCoordinates(raDeg, decDeg)) {
            "Coordonate ICRS invalide pentru calculul BJD_TDB: RA=$raDeg, Dec=$decDeg"
        }
        val jdUtc = 2440587.5 + (unixMs / 86400000.0)
        val jdTt = jdUtc + (ttMinusUtcSeconds(unixMs) / SECONDS_PER_DAY)
        val d = jdTt - 2451545.0

        // Mean anomaly of Earth (Sun) in radians
        val gRad = Math.toRadians(((357.52911 + 0.98560028 * d) % 360.0 + 360.0) % 360.0)
        // TDB - TT periodic relativistic term (~1.657 ms)
        val tdbMinusTtDays = (0.001657 * sin(gRad) + 0.000022 * sin(2.0 * gRad)) / SECONDS_PER_DAY

        // Apparent solar ecliptic longitude and Earth-Sun distance (AU)
        val lSun = ((280.46646 + 0.98564736 * d) % 360.0 + 360.0) % 360.0
        val lambdaSunRad = Math.toRadians(lSun + 1.914602 * sin(gRad) + 0.019993 * sin(2.0 * gRad))
        val rSunAu = 1.00014 - 0.01671 * cos(gRad) - 0.00014 * cos(2.0 * gRad)

        // Roemer light-travel time correction: +r_Earth . n_star / c = -(rSun/c) * cos(beta) * cos(lambda - lambdaSun)
        val ecliptic = equatorialToEcliptic(raDeg, decDeg)
        val lambdaRad = Math.toRadians(ecliptic.lambdaDeg)
        val betaRad = Math.toRadians(ecliptic.betaDeg)
        val roemerDays = -(rSunAu * AU_LIGHT_TIME_SECONDS / SECONDS_PER_DAY) *
            cos(betaRad) * cos(lambdaRad - lambdaSunRad)

        return jdTt + tdbMinusTtDays + roemerDays
    }

    fun supportedConstellationCount(): Int = CONSTELLATION_CENTERS.size

    fun approximateConstellation(raDeg: Double, decDeg: Double): String {
        if (!hasValidIcrsCoordinates(raDeg, decDeg)) return "Necunoscută (coordonate invalide)"
        return getConstellationName(raDeg, decDeg)
    }

    /**
     * Classifies an ICRS (RA, Dec) sky coordinate into its approximate IAU constellation
     * using nearest spherical angular distance to canonical centers of all 88 IAU constellations.
     * Note: Nearest-centroid is an approximation near irregular IAU polygon boundaries.
     */
    private fun getConstellationName(raDeg: Double, decDeg: Double): String {
        val raRad = Math.toRadians(((raDeg % 360.0) + 360.0) % 360.0)
        val decRad = Math.toRadians(decDeg.coerceIn(-90.0, 90.0))

        var bestName = "IAU Region"
        var bestCosDist = -2.0
        for ((name, cRaDeg, cDecDeg) in CONSTELLATION_CENTERS) {
            val cRa = Math.toRadians(cRaDeg)
            val cDec = Math.toRadians(cDecDeg)
            val cosDist = sin(decRad) * sin(cDec) + cos(decRad) * cos(cDec) * cos(raRad - cRa)
            if (cosDist > bestCosDist) {
                bestCosDist = cosDist
                bestName = name
            }
        }
        return "~$bestName (approx.)"
    }

    // Complete 88 IAU constellation catalog with J2000 reference centroids (RA deg, Dec deg)
    private val CONSTELLATION_CENTERS: List<Triple<String, Double, Double>> = listOf(
        Triple("Andromeda", 12.1, 37.4),
        Triple("Antlia", 154.1, -32.5),
        Triple("Apus", 242.2, -75.3),
        Triple("Aquarius", 334.3, -10.8),
        Triple("Aquila", 295.0, 3.4),
        Triple("Ara", 260.6, -56.6),
        Triple("Aries", 39.5, 20.8),
        Triple("Auriga", 91.1, 42.0),
        Triple("Boötes", 220.7, 31.2),
        Triple("Caelum", 70.6, -37.9),
        Triple("Camelopardalis", 132.8, 69.4),
        Triple("Cancer", 129.7, 19.8),
        Triple("Canes Venatici", 196.7, 40.1),
        Triple("Canis Major", 102.4, -22.1),
        Triple("Canis Minor", 114.8, 6.4),
        Triple("Capricornus", 315.7, -18.0),
        Triple("Carina", 130.4, -63.2),
        Triple("Cassiopeia", 19.8, 62.2),
        Triple("Centaurus", 196.1, -47.3),
        Triple("Cepheus", 330.0, 71.0),
        Triple("Cetus", 25.0, -7.2),
        Triple("Chamaeleon", 160.3, -79.2),
        Triple("Circinus", 223.7, -63.0),
        Triple("Columba", 87.9, -35.1),
        Triple("Coma Berenices", 191.8, 23.3),
        Triple("Corona Australis", 281.0, -41.1),
        Triple("Corona Borealis", 237.6, 32.6),
        Triple("Corvus", 186.6, -18.4),
        Triple("Crater", 170.9, -15.9),
        Triple("Crux", 186.7, -60.2),
        Triple("Cygnus", 308.8, 44.5),
        Triple("Delphinus", 310.4, 11.7),
        Triple("Dorado", 78.6, -59.4),
        Triple("Draco", 227.2, 67.0),
        Triple("Equuleus", 317.8, 7.7),
        Triple("Eridanus", 49.5, -28.8),
        Triple("Fornax", 41.9, -31.6),
        Triple("Gemini", 106.1, 22.6),
        Triple("Grus", 336.9, -46.4),
        Triple("Hercules", 260.8, 27.5),
        Triple("Horologium", 49.1, -53.3),
        Triple("Hydra", 174.2, -14.5),
        Triple("Hydrus", 35.1, -70.0),
        Triple("Indus", 329.6, -59.7),
        Triple("Lacerta", 336.9, 46.0),
        Triple("Leo", 160.0, 13.1),
        Triple("Leo Minor", 153.7, 32.1),
        Triple("Lepus", 83.5, -19.0),
        Triple("Libra", 228.0, -15.2),
        Triple("Lupus", 228.3, -42.7),
        Triple("Lynx", 119.9, 47.5),
        Triple("Lyra", 282.8, 36.7),
        Triple("Mensa", 81.2, -77.5),
        Triple("Microscopium", 314.5, -36.3),
        Triple("Monoceros", 105.9, 0.3),
        Triple("Musca", 188.8, -70.2),
        Triple("Norma", 240.0, -51.4),
        Triple("Octans", 345.0, -82.2),
        Triple("Ophiuchus", 260.9, -7.9),
        Triple("Orion", 83.6, 5.9),
        Triple("Pavo", 294.2, -65.8),
        Triple("Pegasus", 340.5, 19.5),
        Triple("Perseus", 47.6, 45.0),
        Triple("Phoenix", 14.0, -48.6),
        Triple("Pictor", 85.6, -53.5),
        Triple("Pisces", 7.2, 13.7),
        Triple("Piscis Austrinus", 334.3, -30.6),
        Triple("Puppis", 113.9, -31.2),
        Triple("Pyxis", 134.3, -27.4),
        Triple("Reticulum", 58.8, -60.0),
        Triple("Sagitta", 294.8, 18.9),
        Triple("Sagittarius", 286.5, -28.5),
        Triple("Scorpius", 253.3, -27.0),
        Triple("Sculptor", 6.6, -32.1),
        Triple("Scutum", 280.1, -9.9),
        Triple("Serpens", 254.3, 6.1),
        Triple("Sextans", 154.1, -2.6),
        Triple("Taurus", 68.0, 14.9),
        Triple("Telescopium", 289.9, -51.0),
        Triple("Triangulum", 32.8, 31.5),
        Triple("Triangulum Australe", 241.2, -65.4),
        Triple("Tucana", 356.6, -65.8),
        Triple("Ursa Major", 169.7, 50.7),
        Triple("Ursa Minor", 225.0, 77.7),
        Triple("Vela", 143.7, -47.2),
        Triple("Virgo", 198.6, -4.2),
        Triple("Volans", 116.9, -69.8),
        Triple("Vulpecula", 303.5, 24.4)
    )
}
