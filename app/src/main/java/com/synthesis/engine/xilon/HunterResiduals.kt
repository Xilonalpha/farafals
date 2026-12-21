package com.synthesis.engine.xilon

import kotlin.math.abs
import kotlin.math.round

internal object HunterResiduals {
    const val MAX_PASSES = 3
    private const val MIN_RETAINED = 200
    private const val MIN_RETAINED_FRACTION = 0.65

    /**
     * Remove observations, not fitted flux. Identical windows are propagated from
     * the frozen A ephemeris and archive matches to both sectors. No B phase tuning.
     * Full duration as half-width provides a margin around ingress and egress.
     */
    fun apply(rows: List<RawFitsCadence>, masks: List<HunterEphemeris>): List<RawFitsCadence> =
        rows.filter { row -> masks.none { e ->
            val t = row.btjd - e.epochBtjd
            abs(t - round(t / e.periodDays) * e.periodDays) <= minOf(e.durationHours / 24, e.periodDays / 8)
        } }

    fun usable(residual: List<RawFitsCadence>, originalSize: Int): Boolean =
        residual.size >= MIN_RETAINED && residual.size >= MIN_RETAINED_FRACTION * originalSize &&
            residual.size < originalSize && residual.last().btjd - residual.first().btjd > 3

    fun coveragePass(pass: Int, covered: Int): Boolean = covered >= if (pass == 1) 3 else 4

    fun passesRepeat(pass: Int, held: SectorCheck): Boolean =
        PlanetHunterPolicy.repeatPass(held.status, held.covered, held.supported, held.hasControlCoverage, held.control) &&
            coveragePass(pass, held.covered)

    /**
     * Fixed temporal split, no retiming/period tuning in B. This is a conservative
     * robustness gate for repeated searches, not an independence or FAP claim.
     */
    fun splitHoldout(rows: List<RawFitsCadence>, ephemeris: HunterEphemeris, depth: Double): List<SectorCheck> {
        if (rows.size < MIN_RETAINED) return emptyList()
        val middle = (rows.first().btjd + rows.last().btjd) / 2
        val (left, right) = rows.partition { it.btjd < middle }
        return listOf(left, right).map {
            predictSector(it, ephemeris.epochBtjd, ephemeris.periodDays, ephemeris.durationHours, depth)
        }
    }

    fun passesSplit(checks: List<SectorCheck>): Boolean = checks.size == 2 && checks.all {
        PlanetHunterPolicy.repeatPass(it.status, it.covered, it.supported, it.hasControlCoverage, it.control) ||
            (it.status == "REPEATED" && it.covered == 2 && it.supported == 2 && it.hasControlCoverage && it.control == 0)
    }

    fun minimumSde(pass: Int): Double = if (pass == 1) 6.0 else 7.0

    fun canMask(matchedKnownSignal: Boolean, independentlyVerified: Boolean): Boolean =
        matchedKnownSignal || independentlyVerified

    /** New policy namespace intentionally replays exhausted single-signal lots once. */
    fun checkpointScope(pair: HunterSectorPair): String = "scope_multiplanet_v1_${pair.name}_"

    fun resumeCursor(savedDigest: String?, currentDigest: String, savedCursor: Long): Long =
        if (savedDigest == currentDigest) savedCursor.coerceAtLeast(0) else 0L
}
