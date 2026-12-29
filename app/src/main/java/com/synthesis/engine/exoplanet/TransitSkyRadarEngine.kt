package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.LiveTransitTarget
import com.synthesis.engine.astrometry.AstrometryEngine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Live Transit Sky Radar & Observation Planner.
 *
 * Propagates linear transit ephemerides with:
 * - Strict positive finite period validation (P > 0)
 * - Explicit separation of IN_PROGRESS transits from upcoming transits
 * - Explicitly approximate geocentric clock with a heliocentric light-time correction
 */
@Singleton
class TransitSkyRadarEngine @Inject constructor() {

    private val astrometryEngine = AstrometryEngine()

    fun computeNextTransit(
        candidateName: String,
        ticId: String,
        constellation: String,
        rightAscension: String,
        declination: String,
        apparentVisualMag: Double?,
        periodDays: Double,
        transitDurationHours: Double,
        epochBtjd: Double?,
        transitDepthPpm: Double?,
        currentBtjd: Double? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): LiveTransitTarget {
        require(periodDays.isFinite() && periodDays > 0.0) {
            "Perioada orbitală trebuie să fie finită și strict pozitivă (primit: $periodDays zile)."
        }
        require(epochBtjd == null || epochBtjd.isFinite()) {
            "Epoca de referință BTJD trebuie să fie finită (primit: $epochBtjd)."
        }
        val durationHours = transitDurationHours.takeIf {
            it.isFinite() && it > 0.0 && it / 24.0 < periodDays
        }
        // A missing barycentric estimate must not be replaced by a clock on a different scale.
        val resolvedTime = if (currentBtjd != null) {
            currentBtjd.takeIf(Double::isFinite)
        } else {
            computeTargetBtjdOrNull(nowMillis, rightAscension, declination)
        }
        val prediction = if (epochBtjd != null && resolvedTime != null && durationHours != null) {
            predict(epochBtjd, periodDays, durationHours, resolvedTime)
        } else null

        val feasibility = when {
            apparentVisualMag == null || !apparentVisualMag.isFinite() || transitDepthPpm == null || !transitDepthPpm.isFinite() || transitDepthPpm <= 0.0 || transitDepthPpm >= 1e6 ->
                "UNKNOWN (insufficient physical parameters)"
            apparentVisualMag <= 11.0 && transitDepthPpm >= 2000.0 ->
                "★ HIGH (Accessible to 8\" SCT + CMOS Camera)"
            apparentVisualMag <= 12.5 && transitDepthPpm >= 1000.0 ->
                "MEDIUM (Requires 11-14\" Telescope + Guiding)"
            transitDepthPpm < 500.0 ->
                "DEEP SPACE (Requires Keck/VLT/JWST or High-Precision Stacking)"
            else ->
                "MODERATE (Feasible under dark skies with photometric filters)"
        }

        return LiveTransitTarget(
            candidateName = candidateName,
            ticId = ticId,
            constellation = constellation,
            rightAscension = rightAscension,
            declination = declination,
            apparentVisualMag = apparentVisualMag,
            periodDays = periodDays,
            transitDurationHours = durationHours,
            nextTransitEpochBtjd = prediction?.midpoint,
            hoursUntilIngress = prediction?.hoursUntilIngress,
            transitDepthPpm = transitDepthPpm,
            amateurTelescopeFeasibility = feasibility,
            isInProgress = prediction?.inProgress == true,
            timeScale = if (prediction != null) "BTJD" else "UNAVAILABLE"
        )
    }

    private data class Prediction(val midpoint: Double, val hoursUntilIngress: Double, val inProgress: Boolean)

    private fun predict(epoch: Double, period: Double, durationHours: Double, time: Double): Prediction? {
        val halfDuration = durationHours / 48.0
        val cycles = (time - epoch) / period
        val previous = epoch + floor(cycles) * period
        val following = epoch + ceil(cycles) * period
        // Guard nonfinite arithmetic and values that cannot resolve a transit window at this epoch.
        if (!previous.isFinite() || !following.isFinite() || previous + halfDuration <= previous - halfDuration ||
            following + halfDuration <= following - halfDuration
        ) return null
        for (midpoint in listOf(previous, following)) {
            if (time in (midpoint - halfDuration)..(midpoint + halfDuration)) {
                return Prediction(midpoint, 0.0, true)
            }
        }
        val midpoint = if (following - halfDuration > time) following else following + period
        val hours = (midpoint - halfDuration - time) * 24.0
        return if (midpoint.isFinite() && hours.isFinite() && hours > 0.0) Prediction(midpoint, hours, false) else null
    }

    /**
     * Approximates target-specific BTJD using [AstrometryEngine.unixMsToBjdTdb], which uses a
     * heliocentric approximation, not a numerically validated barycentric ephemeris.
     * Returns null when coordinates are unparseable or out of valid ICRS range (never labels JD_TT as BTJD).
     */
    fun computeTargetBtjdOrNull(unixMs: Long, raStr: String, decStr: String): Double? {
        val coordinates = parseTargetCoordinates(raStr, decStr) ?: return null
        return computeTargetBtjd(unixMs, coordinates)
    }

    internal data class TargetCoordinates(val raDegrees: Double, val decDegrees: Double)

    /** Bare RA is degrees, while textual sexagesimal RA is in hours. */
    internal fun parseTargetCoordinates(ra: String, dec: String): TargetCoordinates? {
        val raDeg = parseRaToDegrees(ra) ?: return null
        val decDeg = parseDecToDegrees(dec) ?: return null
        if (!astrometryEngine.hasValidIcrsCoordinates(raDeg, decDeg)) return null
        return TargetCoordinates(raDeg, decDeg)
    }

    internal fun computeTargetBtjd(unixMs: Long, coordinates: TargetCoordinates): Double =
        astrometryEngine.unixMsToBjdTdb(unixMs, coordinates.raDegrees, coordinates.decDegrees) - 2457000.0

    /**
     * Approximate target-specific BTJD; throws IllegalArgumentException if coordinates cannot be parsed into valid ICRS.
     */
    fun computeTargetBtjd(unixMs: Long, raStr: String, decStr: String): Double {
        return computeTargetBtjdOrNull(unixMs, raStr, decStr)
            ?: throw IllegalArgumentException("Coordonate ICRS neparsabile pentru calcul BTJD: RA='$raStr', Dec='$decStr'")
    }

    private fun parseRaToDegrees(raw: String): Double? {
        parseDecimal(raw)?.let { return it.takeIf { deg -> deg in 0.0..360.0 }?.rem(360.0) }
        return parseSexagesimal(raw, raPattern, maxMajor = 24)?.let { (it * 15.0) % 360.0 }
    }

    private fun parseDecToDegrees(raw: String): Double? {
        parseDecimal(raw)?.let { return it.takeIf { deg -> deg in -90.0..90.0 } }
        return parseSexagesimal(raw, decPattern, maxMajor = 90)
    }

    private fun parseDecimal(raw: String): Double? = raw.trim().takeIf(decimalPattern::matches)?.toDoubleOrNull()

    private fun parseSexagesimal(raw: String, unitsPattern: Regex, maxMajor: Int): Double? {
        val clean = raw.trim().replace('−', '-')
        val match = unitsPattern.matchEntire(clean) ?: colonPattern.matchEntire(clean)
            ?: spacedPattern.matchEntire(clean) ?: return null
        val (signedMajor, minutes, seconds) = match.destructured
        if (maxMajor == 24 && signedMajor.startsWith("-")) return null
        val major = signedMajor.toIntOrNull()?.let { kotlin.math.abs(it) } ?: return null
        val minute = minutes.toIntOrNull() ?: return null
        val second = if (seconds.isBlank()) 0.0 else seconds.toDoubleOrNull() ?: return null
        if (major > maxMajor || minute !in 0..59 || second !in 0.0..<60.0 ||
            (major == maxMajor && (minute != 0 || second != 0.0))
        ) return null
        val degrees = major + minute / 60.0 + second / 3600.0
        return if (signedMajor.startsWith("-")) -degrees else degrees
    }

    private companion object {
        val decimalPattern = Regex("""[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")
        val colonPattern = Regex("""([+-]?[0-9]{1,2}):([0-9]{1,2})(?::([0-9]{1,2}(?:\.[0-9]+)?))?""")
        val spacedPattern = Regex("""([+-]?[0-9]{1,2})\s+([0-9]{1,2})(?:\s+([0-9]{1,2}(?:\.[0-9]+)?))?""")
        val raPattern = Regex("""([+]?[0-9]{1,2})[hH]\s*([0-9]{1,2})[mM](?:\s*([0-9]{1,2}(?:\.[0-9]+)?)[sS])?""")
        val decPattern = Regex("""([+-]?[0-9]{1,2})[°dD]\s*([0-9]{1,2})['′mM](?:\s*([0-9]{1,2}(?:\.[0-9]+)?)["″sS])?""")
    }
}
