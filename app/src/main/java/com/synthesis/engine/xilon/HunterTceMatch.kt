package com.synthesis.engine.xilon

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round

internal data class HunterEphemeris(val tic: Long, val periodDays: Double, val epochBtjd: Double, val durationHours: Double) {
    init {
        require(tic > 0 && periodDays.isFinite() && periodDays > 0 && epochBtjd.isFinite() &&
            durationHours.isFinite() && durationHours > 0 && durationHours / 24 < periodDays)
    }
}

internal data class HunterTceMatch(val multiplier: Int, val localPeriodIsLonger: Boolean,
    val relativePeriodError: Double, val maximumPhaseErrorDays: Double, val allowedPhaseErrorDays: Double,
    val predictedLongEvents: Long)

internal object HunterTceMatcher {
    /** A span alone can bridge gaps. Require cadence coverage in both predicted
     * transit windows at two distinct long cycles before acting on an association.
     * This is a geometric check, not a claim that two flux dips were measured. */
    fun hasPairedCoverage(match: HunterTceMatch, local: HunterEphemeris, archive: HunterEphemeris,
                          timesBtjd: Sequence<Double>): Boolean {
        if (match.predictedLongEvents < 2 || local.tic != archive.tic) return false
        val long = if (match.localPeriodIsLonger) local else archive
        val short = if (match.localPeriodIsLonger) archive else local
        fun coveredCycle(time: Double, ephemeris: HunterEphemeris): Double? {
            val phase = (time - ephemeris.epochBtjd) / ephemeris.periodDays
            if (!phase.isFinite() || abs(phase) >= (1L shl 50)) return null
            val cycle = round(phase)
            return cycle.takeIf { abs(phase - cycle) <= ephemeris.durationHours / (48 * ephemeris.periodDays) }
        }
        var first: Double? = null
        for (t in timesBtjd) {
            val cycle = coveredCycle(t, long) ?: continue
            if (coveredCycle(t, short) == null) continue
            if (first == null) first = cycle else if (cycle != first) return true
        }
        return false
    }

    // Identification heuristic, not a significance or confirmation test.
    // Compare 1:1 and simple aliases across the photometric time span, in BTJD/TDB.
    fun compare(local: HunterEphemeris, archive: HunterEphemeris, startBtjd: Double, endBtjd: Double): HunterTceMatch? {
        require(startBtjd.isFinite() && endBtjd.isFinite() && startBtjd <= endBtjd)
        if (local.tic != archive.tic) return null
        val localLonger = local.periodDays >= archive.periodDays
        val (long, short) = if (localLonger) local to archive else archive to local
        val ratio = (1..3).minByOrNull { abs(long.periodDays / short.periodDays - it) } ?: return null
        val error = abs(long.periodDays - ratio * short.periodDays) / long.periodDays
        if (error > 0.01) return null
        val tolerance = minOf(short.periodDays * 0.10, maxOf(2.0 / 1440, (local.durationHours + archive.durationHours) / 48))
        // A single short-cycle index at the first included long transit fixes
        // cycle identity. Do not separately re-wrap phases at each endpoint:
        // with that rule a cycle slip could look like fresh agreement.
        val qStart = (startBtjd - long.epochBtjd) / long.periodDays
        val qEnd = (endBtjd - long.epochBtjd) / long.periodDays
        val exactIndexLimit = 1L shl 50
        if (!qStart.isFinite() || !qEnd.isFinite() ||
            abs(qStart) >= exactIndexLimit || abs(qEnd) >= exactIndexLimit) return null
        val first = ceil(qStart).toLong()
        val last = floor(qEnd).toLong()
        if (last < first) return null
        val firstFromShort = (long.epochBtjd - short.epochBtjd) + first * long.periodDays
        val shortIndex = round(firstFromShort / short.periodDays)
        val shortFinal = shortIndex + ratio.toDouble() * (last - first)
        if (!shortIndex.isFinite() || !shortFinal.isFinite() ||
            abs(shortIndex) >= exactIndexLimit || abs(shortFinal) >= exactIndexLimit) return null
        val firstResidual = firstFromShort - shortIndex * short.periodDays
        val perLongCycle = long.periodDays - ratio * short.periodDays
        val lastResidual = firstResidual + (last - first) * perLongCycle
        // The signed residual is affine in the long-cycle index. Its largest
        // absolute value on the integer interval occurs at one endpoint.
        val maxPhase = maxOf(abs(firstResidual), abs(lastResidual))
        val conservativeRateDrift = abs(perLongCycle) * ((endBtjd - startBtjd) / long.periodDays + 1)
        return if (maxPhase.isFinite() && maxPhase <= tolerance && conservativeRateDrift <= 2 * tolerance)
            HunterTceMatch(ratio, localLonger, error, maxPhase, tolerance, last - first + 1) else null
    }
}
