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
 * - Unified AstrometryEngine Roemer light-time BTJD calculation with explicit timeScale reporting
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
        apparentVisualMag: Double,
        periodDays: Double,
        transitDurationHours: Double,
        epochBtjd: Double,
        transitDepthPpm: Double,
        currentBtjd: Double? = null
    ): LiveTransitTarget {
        require(periodDays.isFinite() && periodDays > 0.0) {
            "Perioada orbitală trebuie să fie finită și strict pozitivă (primit: $periodDays zile)."
        }
        require(epochBtjd.isFinite()) {
            "Epoca de referință BTJD trebuie să fie finită (primit: $epochBtjd)."
        }
        val safeDurationHours = if (transitDurationHours.isFinite() && transitDurationHours >= 0.0) transitDurationHours else 0.0

        val (resolvedCurrentTime, resolvedTimeScale) = if (currentBtjd != null && currentBtjd.isFinite()) {
            currentBtjd to "BTJD"
        } else {
            val exactBtjd = computeTargetBtjdOrNull(
                unixMs = System.currentTimeMillis(),
                raStr = rightAscension,
                decStr = declination
            )
            if (exactBtjd != null) {
                exactBtjd to "BTJD"
            } else {
                val jdUtc = (System.currentTimeMillis() / 86_400_000.0) + 2440587.5
                val jdTt = jdUtc + (69.184 / 86_400.0)
                (jdTt - 2457000.0) to "JD_TT_MINUS_2457000_NO_ROEMER"
            }
        }

        val halfDurationDays = (safeDurationHours / 2.0) / 24.0
        val cyclesElapsed = (resolvedCurrentTime - epochBtjd) / periodDays

        // Check if a transit is currently IN PROGRESS (between ingress and egress of floor or ceil cycle)
        val floorCycle = floor(cyclesElapsed)
        val ceilCycle = ceil(cyclesElapsed)
        val floorEpoch = epochBtjd + floorCycle * periodDays
        val ceilEpoch = epochBtjd + ceilCycle * periodDays

        val inProgressEpoch: Double? = when {
            resolvedCurrentTime in (floorEpoch - halfDurationDays)..(floorEpoch + halfDurationDays) -> floorEpoch
            resolvedCurrentTime in (ceilEpoch - halfDurationDays)..(ceilEpoch + halfDurationDays) -> ceilEpoch
            else -> null
        }

        val isInProgress = inProgressEpoch != null
        val nextEpoch: Double
        val hoursUntilIngress: Double

        if (isInProgress) {
            nextEpoch = inProgressEpoch!!
            hoursUntilIngress = 0.0
        } else {
            // Next transit whose egress is strictly in the future
            val candidateEpoch = if (ceilEpoch - halfDurationDays > resolvedCurrentTime) {
                ceilEpoch
            } else {
                epochBtjd + (ceilCycle + 1.0) * periodDays
            }
            nextEpoch = candidateEpoch
            hoursUntilIngress = ((nextEpoch - halfDurationDays - resolvedCurrentTime) * 24.0).coerceAtLeast(0.0)
        }

        val feasibility = when {
            !apparentVisualMag.isFinite() || !transitDepthPpm.isFinite() || transitDepthPpm <= 0.0 || transitDepthPpm >= 1e6 ->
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
            transitDurationHours = safeDurationHours,
            nextTransitEpochBtjd = nextEpoch,
            hoursUntilIngress = hoursUntilIngress,
            transitDepthPpm = transitDepthPpm,
            amateurTelescopeFeasibility = feasibility,
            isInProgress = isInProgress,
            timeScale = resolvedTimeScale
        )
    }

    /**
     * Computes target-specific BTJD (BJD_TDB - 2457000.0) via unified [AstrometryEngine.unixMsToBjdTdb].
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
     * Target-specific BTJD; throws IllegalArgumentException if coordinates cannot be parsed into valid ICRS.
     */
    fun computeTargetBtjd(unixMs: Long, raStr: String, decStr: String): Double {
        return computeTargetBtjdOrNull(unixMs, raStr, decStr)
            ?: throw IllegalArgumentException("Coordonate ICRS neparsabile pentru calcul BTJD: RA='$raStr', Dec='$decStr'")
    }

    private fun parseRaToDegrees(raw: String): Double? {
        val clean = raw.trim()
        clean.toDoubleOrNull()?.let { deg ->
            return if (deg.isFinite() && deg in 0.0..360.0) deg else null
        }
        val nums = Regex("[-+]?\\d+(?:\\.\\d+)?").findAll(clean).mapNotNull { it.value.toDoubleOrNull() }.toList()
        if (nums.size >= 2) {
            val h = nums[0]
            val m = nums[1]
            val s = nums.getOrElse(2) { 0.0 }
            if (h !in 0.0..24.0 || m < 0.0 || m >= 60.0 || s < 0.0 || s >= 60.0 || nums.size > 3) return null
            val deg = (h + m / 60.0 + s / 3600.0) * 15.0
            return if (deg in 0.0..360.0) deg % 360.0 else null
        }
        return null
    }

    private fun parseDecToDegrees(raw: String): Double? {
        val clean = raw.trim()
        clean.toDoubleOrNull()?.let { deg ->
            return if (deg.isFinite() && deg in -90.0..90.0) deg else null
        }
        val sign = if (clean.startsWith("-")) -1.0 else 1.0
        val nums = Regex("\\d+(?:\\.\\d+)?").findAll(clean).mapNotNull { it.value.toDoubleOrNull() }.toList()
        if (nums.size >= 2) {
            val d = nums[0]
            val m = nums[1]
            val s = nums.getOrElse(2) { 0.0 }
            if (d !in 0.0..90.0 || m < 0.0 || m >= 60.0 || s < 0.0 || s >= 60.0 || nums.size > 3) return null
            val deg = sign * (d + m / 60.0 + s / 3600.0)
            return if (deg in -90.0..90.0) deg else null
        }
        return null
    }
}
