package com.synthesis.engine.xilon

import kotlin.math.abs
import kotlin.math.round

internal data class HunterEphemeris(val tic: Long, val periodDays: Double, val epochBtjd: Double, val durationHours: Double) {
    init {
        require(tic > 0 && periodDays.isFinite() && periodDays > 0 && epochBtjd.isFinite() &&
            durationHours.isFinite() && durationHours > 0 && durationHours / 24 < periodDays)
    }
}

internal data class HunterTceMatch(val multiplier: Int, val localPeriodIsLonger: Boolean,
    val relativePeriodError: Double, val maximumPhaseErrorDays: Double, val allowedPhaseErrorDays: Double)

internal object HunterTceMatcher {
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
        fun phase(at: Double): Double {
            val later = long.epochBtjd + round((at - long.epochBtjd) / long.periodDays) * long.periodDays
            val offset = later - short.epochBtjd
            return abs(offset - round(offset / short.periodDays) * short.periodDays)
        }
        val drift = error * (endBtjd - startBtjd + long.periodDays)
        val maxPhase = maxOf(phase(startBtjd), phase((startBtjd + endBtjd) / 2), phase(endBtjd))
        return if (maxPhase <= tolerance && drift <= 2 * tolerance)
            HunterTceMatch(ratio, localLonger, error, maxPhase, tolerance) else null
    }
}
