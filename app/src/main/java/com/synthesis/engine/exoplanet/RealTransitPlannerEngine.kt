package com.synthesis.engine.exoplanet

import com.google.gson.JsonArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import okhttp3.OkHttpClient
import okhttp3.Request
import com.google.gson.JsonParser
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import com.synthesis.engine.astrometry.AstrometryEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.sin

data class ObservableTransitEvent(
    val planetName: String,
    val hostStar: String,
    val raDeg: Double,
    val decDeg: Double,
    val vMag: Double?,
    val depthPpm: Double,
    val depthMmag: Double,
    val durationHours: Double,
    val periodDays: Double,
    val ingressEpochMs: Long,
    val midTransitEpochMs: Long,
    val egressEpochMs: Long,
    val ingressAltDeg: Double,
    val midAltDeg: Double,
    val egressAltDeg: Double,
    val midAzDeg: Double,
    val sunAltAtMidDeg: Double,
    val moonSeparationDeg: Double,
    val moonIlluminationPct: Double,
    val isFullTransitDark: Boolean,
    val localWindowLabel: String,
    val propagatedTimingUncertaintyMinutes: Double? = null,
    val bjdInverseNote: String = "Fereastră estimată: corecție heliocentrică geocentrică aproximativă, nu efemeridă baricentrică validată."
)

data class TransitPlannerSnapshot(
    val observerLatDeg: Double,
    val observerLonDeg: Double,
    val observerLabel: String,
    val computedAtMs: Long,
    val lookaheadDays: Int,
    val planetsEvaluated: Int,
    val events: List<ObservableTransitEvent>,
    val selectionFilterSummary: String = "NASA PSCompPars • BJD-TDB • same ephemeris reference",
    val filter: TransitPlannerFilter = TransitPlannerFilter(),
    val archiveRowsRead: Int = 0
)

/**
 * Real Exoplanet Transit Observation Planner:
 * Queries live NASA Exoplanet Archive `pscomppars` for transiting planets with compatible published ephemerides
 * with ephemerides and uncertainties (pl_tranmid, pl_tranmiderr1/2, pl_orbper, pl_orbpererr1/2),
 * propagates ephemeris timing uncertainty, and uses spherical astronomy for local visibility.
 */
@Singleton
class RealTransitPlannerEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val astrometryEngine: AstrometryEngine
) {
    private data class EphemerisPlanet(
        val plName: String,
        val hostName: String,
        val raDeg: Double,
        val decDeg: Double,
        val periodDays: Double,
        val periodErrDays: Double?,
        val t0Bjd: Double,
        val t0ErrDays: Double?,
        val durationHours: Double,
        val depthPpm: Double,
        val vMag: Double?
    )

    suspend fun computeUpcomingObservableTransits(
        observerLatDeg: Double,
        observerLonDeg: Double,
        observerLabel: String,
        lookaheadDays: Int = 7,
        minAltitudeDeg: Double = 25.0,
        filter: TransitPlannerFilter = TransitPlannerFilter()
    ): Result<TransitPlannerSnapshot> = withContext(Dispatchers.IO) {
        try {
            require(lookaheadDays > 0 && observerLatDeg in -90.0..90.0 && observerLonDeg in -180.0..180.0 &&
                minAltitudeDeg in 0.0..90.0) { "Invalid observer geometry or planning horizon" }
            val (planets, archiveRows) = fetchLiveTransitingEphemerides(filter)
            val nowMs = System.currentTimeMillis()
            val events = mutableListOf<ObservableTransitEvent>()
            val timeFmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).apply {
                timeZone = TimeZone.getDefault()
            }
            val hmFmt = SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
                timeZone = TimeZone.getDefault()
            }

            for (p in planets) {
                val depthMmag = depthPpmToMillimag(p.depthPpm) ?: continue
                val halfDurDays = (p.durationHours / 24.0) * 0.5
                val nowBjd = astrometryEngine.unixMsToBjdTdb(nowMs, p.raDeg, p.decDeg)
                val endBjd = nowBjd + lookaheadDays.toDouble()
                for (n in transitEpochRange(nowBjd - halfDurDays, endBjd, p.t0Bjd, p.periodDays)) {
                    ensureActive()
                    val midBjd = p.t0Bjd + n * p.periodDays
                    if (midBjd < nowBjd - halfDurDays || midBjd > endBjd) continue

                    // SYN-165: Invert the approximate heliocentric timing model for a screening estimate, not precision timing.
                    val midJd = invertBjdTdbToJdUtc(midBjd, p.raDeg, p.decDeg)
                    val ingJd = midJd - halfDurDays
                    val egrJd = midJd + halfDurDays

                    // SYN-163: Screening estimate assuming zero covariance; not total predictive timing uncertainty.
                    val timingUncMin: Double? = if (p.t0ErrDays != null && p.periodErrDays != null &&
                        p.t0ErrDays.isFinite() && p.t0ErrDays >= 0.0 &&
                        p.periodErrDays.isFinite() && p.periodErrDays >= 0.0) {
                        (kotlin.math.hypot(p.t0ErrDays, n.toDouble() * p.periodErrDays) * 1440.0).takeIf { it.isFinite() }
                    } else null

                    val sunMid = solarAltDeg(midJd, observerLatDeg, observerLonDeg)
                    val sunIng = solarAltDeg(ingJd, observerLatDeg, observerLonDeg)
                    val sunEgr = solarAltDeg(egrJd, observerLatDeg, observerLonDeg)

                    if (filter.twilight.accepts(sunMid)) {
                        val (altIng, _) = altAzDeg(p.raDeg, p.decDeg, ingJd, observerLatDeg, observerLonDeg)
                        val (altMid, azMid) = altAzDeg(p.raDeg, p.decDeg, midJd, observerLatDeg, observerLonDeg)
                        val (altEgr, _) = altAzDeg(p.raDeg, p.decDeg, egrJd, observerLatDeg, observerLonDeg)

                        if (altMid >= minAltitudeDeg && (altIng >= 15.0 || altEgr >= 15.0)) {
                            val moon = lunarCoordsAndPhase(midJd)
                            val moonSep = angularSeparationDeg(p.raDeg, p.decDeg, moon.raDeg, moon.decDeg)
                            val fullDark = filter.twilight.accepts(sunIng) && filter.twilight.accepts(sunEgr) && altIng >= minAltitudeDeg && altEgr >= minAltitudeDeg
                            val ingMs = jdToUnixMs(ingJd)
                            val midMs = jdToUnixMs(midJd)
                            val egrMs = jdToUnixMs(egrJd)

                            events.add(
                                ObservableTransitEvent(
                                    planetName = p.plName,
                                    hostStar = p.hostName,
                                    raDeg = p.raDeg,
                                    decDeg = p.decDeg,
                                    vMag = p.vMag,
                                    depthPpm = p.depthPpm,
                                    depthMmag = depthMmag,
                                    durationHours = p.durationHours,
                                    periodDays = p.periodDays,
                                    ingressEpochMs = ingMs,
                                    midTransitEpochMs = midMs,
                                    egressEpochMs = egrMs,
                                    ingressAltDeg = altIng,
                                    midAltDeg = altMid,
                                    egressAltDeg = altEgr,
                                    midAzDeg = azMid,
                                    sunAltAtMidDeg = sunMid,
                                    moonSeparationDeg = moonSep,
                                    moonIlluminationPct = moon.illuminationPct,
                                    isFullTransitDark = fullDark,
                                    localWindowLabel = "${timeFmt.format(Date(ingMs))} – ${hmFmt.format(Date(egrMs))}",
                                    propagatedTimingUncertaintyMinutes = timingUncMin
                                )
                            )
                        }
                    }
                }
            }

            Result.success(
                TransitPlannerSnapshot(
                    observerLatDeg = observerLatDeg,
                    observerLonDeg = observerLonDeg,
                    observerLabel = observerLabel,
                    computedAtMs = nowMs,
                    lookaheadDays = lookaheadDays,
                    planetsEvaluated = planets.size,
                    events = events.sortedBy { it.midTransitEpochMs },
                    filter = filter,
                    archiveRowsRead = archiveRows
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * SYN-165: Two-iteration UTC estimate using a heliocentric approximation to the barycentric correction.
     * Numerical convergence is not a bound on physical accuracy.
     */
    fun invertBjdTdbToJdUtc(targetBjdTdb: Double, raDeg: Double, decDeg: Double): Double {
        var jdEst = targetBjdTdb
        repeat(2) {
            val estMs = jdToUnixMs(jdEst)
            val offsetDays = astrometryEngine.unixMsToBjdTdb(estMs, raDeg, decDeg) - unixMsToJd(estMs)
            jdEst = targetBjdTdb - offsetDays
        }
        return jdEst
    }

    private suspend fun fetchLiveTransitingEphemerides(filter: TransitPlannerFilter): Pair<List<EphemerisPlanet>, Int> {
        val out = mutableListOf<EphemerisPlanet>()
        val seen = hashSetOf<String>()
        var after: String? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            val encoded = URLEncoder.encode(transitPlannerArchiveQuery(after), "UTF-8")
            val url = "https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=$encoded&format=json"
            val req = Request.Builder().url(url).get().build()
            val bodyText = okHttpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "NASA Exoplanet Archive TAP HTTP ${resp.code}; incomplete scan" }
                checkNotNull(resp.body?.string()) { "NASA Exoplanet Archive TAP returned no body" }
            }
            val arr: JsonArray = JsonParser.parseString(bodyText).asJsonArray
            if (arr.size() == 0) break
            for (row in arr) {
                val name = row.asJsonObject.get("pl_name").asString
                check(name.isNotBlank() && seen.add(name)) { "NASA TAP repeated a pagination key; incomplete scan" }
                after = name
            }
            parsePage(arr, out, filter)
        }
        return out to seen.size
    }

    private fun parsePage(arr: JsonArray, out: MutableList<EphemerisPlanet>, filter: TransitPlannerFilter) {
        for (elem in arr) {
            if (!elem.isJsonObject) continue
            val o = elem.asJsonObject
            if (!hasExplicitBjdTdbScale(o.get("pl_tranmid_systemref")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString)) continue
            fun ref(field: String): String? =
                o.get(field)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            if (!hasMatchedEpochPeriodReferences(ref("pl_tranmid_reflink"), ref("pl_orbper_reflink"))) continue
            val name = o.get("pl_name")?.takeIf { !it.isJsonNull }?.asString ?: continue
            val host = o.get("hostname")?.takeIf { !it.isJsonNull }?.asString ?: name
            val ra = o.get("ra")?.takeIf { !it.isJsonNull }?.asDouble ?: continue
            val dec = o.get("dec")?.takeIf { !it.isJsonNull }?.asDouble ?: continue
            val per = o.get("pl_orbper")?.takeIf { !it.isJsonNull }?.asDouble ?: continue
            val perErr1 = o.get("pl_orbpererr1")?.takeIf { !it.isJsonNull }?.asDouble?.let { abs(it) }
            val perErr2 = o.get("pl_orbpererr2")?.takeIf { !it.isJsonNull }?.asDouble?.let { abs(it) }
            val perErr = listOfNotNull(perErr1, perErr2).maxOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
            val t0 = o.get("pl_tranmid")?.takeIf { !it.isJsonNull }?.asDouble ?: continue
            val t0Err1 = o.get("pl_tranmiderr1")?.takeIf { !it.isJsonNull }?.asDouble?.let { abs(it) }
            val t0Err2 = o.get("pl_tranmiderr2")?.takeIf { !it.isJsonNull }?.asDouble?.let { abs(it) }
            val t0Err = listOfNotNull(t0Err1, t0Err2).maxOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
            val durH = o.get("pl_trandur")?.takeIf { !it.isJsonNull }?.asDouble ?: continue
            val rawDep = o.get("pl_trandep")?.takeIf { !it.isJsonNull }?.asDouble ?: continue
            if (!astrometryEngine.hasValidIcrsCoordinates(ra, dec) || !per.isFinite() || per <= 0.0 ||
                !t0.isFinite() || !durH.isFinite() || durH !in 0.0..(24.0 * per)) continue
            val depthPpm = pscompparsDepthPercentToPpm(rawDep) ?: continue
            val vMag = o.get("sy_vmag")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf(Double::isFinite)
            if (!filter.accepts(per, durH, depthPpm, vMag)) continue
            out.add(EphemerisPlanet(name, host, ra, dec, per, perErr, t0, t0Err, durH, depthPpm, vMag))
        }
    }

    companion object {
        // NASA PSCompPars distinguishes BJD-TDB, BJD-UTC, HJD and missing time standards.
        internal fun hasExplicitBjdTdbScale(raw: String?): Boolean = raw?.trim() == "BJD-TDB"

        // PSCompPars can combine ephemeris parameters from different publications.
        internal fun hasMatchedEpochPeriodReferences(epoch: String?, period: String?): Boolean =
            !epoch.isNullOrBlank() && epoch == period

        /**
         * Converts NASA Exoplanet Archive `pscomppars.pl_trandep` (documented strictly in percent `%`)
         * to parts-per-million (`ppm`). Rejects non-finite or physically out-of-range values (>= 100% or <= 0%).
         */
        fun pscompparsDepthPercentToPpm(depthPercent: Double?): Double? {
            if (depthPercent == null || !depthPercent.isFinite() || depthPercent <= 0.0 || depthPercent >= 100.0) {
                return null
            }
            return depthPercent * 10_000.0
        }

        /**
         * SYN-166: Exact Pogson millimagnitude depth conversion without clamping remaining flux at 0.01 (5000 mmag cap).
         * Rejects physically invalid depths (<= 0 or >= 1e6 ppm).
         */
        fun depthPpmToMillimag(depthPpm: Double): Double? {
            if (!depthPpm.isFinite() || depthPpm <= 0.0 || depthPpm >= 1_000_000.0) return null
            val remainingFlux = 1.0 - (depthPpm / 1_000_000.0)
            if (remainingFlux <= 0.0) return null
            return -2500.0 * log10(remainingFlux)
        }
    }

    private fun unixMsToJd(ms: Long): Double = (ms / 86_400_000.0) + 2440587.5

    private fun jdToUnixMs(jd: Double): Long = ((jd - 2440587.5) * 86_400_000.0).toLong()

    private fun gmstDeg(jd: Double): Double {
        val d = jd - 2451545.0
        val t = d / 36525.0
        var gmst = 280.46061837 + 360.98564736629 * d + 0.000387933 * t * t - (t * t * t) / 38710000.0
        gmst %= 360.0
        if (gmst < 0.0) gmst += 360.0
        return gmst
    }

    private fun altAzDeg(raDeg: Double, decDeg: Double, jd: Double, latDeg: Double, lonDeg: Double): Pair<Double, Double> {
        val lst = (gmstDeg(jd) + lonDeg + 360.0) % 360.0
        val haRad = Math.toRadians(((lst - raDeg + 540.0) % 360.0) - 180.0)
        val decRad = Math.toRadians(decDeg)
        val latRad = Math.toRadians(latDeg)

        val sinAlt = (sin(decRad) * sin(latRad) + cos(decRad) * cos(latRad) * cos(haRad)).coerceIn(-1.0, 1.0)
        val altRad = asin(sinAlt)
        val east = -cos(decRad) * sin(haRad)
        val north = sin(decRad) * cos(latRad) - cos(decRad) * sin(latRad) * cos(haRad)
        val azDeg = (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0
        return Pair(Math.toDegrees(altRad), azDeg)
    }

    private fun solarRaDecDeg(jd: Double): Pair<Double, Double> {
        val n = jd - 2451545.0
        val l = (280.460 + 0.9856474 * n) % 360.0
        val g = Math.toRadians((357.528 + 0.9856003 * n) % 360.0)
        val lambda = Math.toRadians((l + 1.915 * sin(g) + 0.020 * sin(2.0 * g)) % 360.0)
        val eps = Math.toRadians(23.439 - 0.0000004 * n)
        var ra = Math.toDegrees(atan2(cos(eps) * sin(lambda), cos(lambda)))
        if (ra < 0.0) ra += 360.0
        val dec = Math.toDegrees(asin((sin(eps) * sin(lambda)).coerceIn(-1.0, 1.0)))
        return Pair(ra, dec)
    }

    private fun solarAltDeg(jd: Double, latDeg: Double, lonDeg: Double): Double {
        val (sRa, sDec) = solarRaDecDeg(jd)
        return altAzDeg(sRa, sDec, jd, latDeg, lonDeg).first
    }

    private data class LunarState(val raDeg: Double, val decDeg: Double, val illuminationPct: Double)

    private fun lunarCoordsAndPhase(jd: Double): LunarState {
        // Low-precision Meeus geocentric lunar ephemeris (~0.3 deg accuracy, ample for Moon separation & phase)
        val d = jd - 2451545.0
        val l = (218.316 + 13.176396 * d) % 360.0
        val m = Math.toRadians((134.963 + 13.064993 * d) % 360.0)
        val f = Math.toRadians((93.272 + 13.229350 * d) % 360.0)
        val lon = Math.toRadians((l + 6.289 * sin(m)) % 360.0)
        val lat = Math.toRadians(5.128 * sin(f))
        val eps = Math.toRadians(23.439)

        val sinDec = (sin(lat) * cos(eps) + cos(lat) * sin(eps) * sin(lon)).coerceIn(-1.0, 1.0)
        val dec = Math.toDegrees(asin(sinDec))
        val y = sin(lon) * cos(eps) - kotlin.math.tan(lat) * sin(eps)
        val x = cos(lon)
        var ra = Math.toDegrees(atan2(y, x))
        if (ra < 0.0) ra += 360.0

        val (sunRa, sunDec) = solarRaDecDeg(jd)
        val elongRad = Math.toRadians(angularSeparationDeg(ra, dec, sunRa, sunDec))
        val illumPct = ((1.0 - cos(elongRad)) * 50.0).coerceIn(0.0, 100.0)
        return LunarState(ra, dec, illumPct)
    }

    private fun angularSeparationDeg(ra1Deg: Double, dec1Deg: Double, ra2Deg: Double, dec2Deg: Double): Double {
        val r1 = Math.toRadians(ra1Deg)
        val d1 = Math.toRadians(dec1Deg)
        val r2 = Math.toRadians(ra2Deg)
        val d2 = Math.toRadians(dec2Deg)
        val cosSep = (sin(d1) * sin(d2) + cos(d1) * cos(d2) * cos(r1 - r2)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cosSep))
    }
}
