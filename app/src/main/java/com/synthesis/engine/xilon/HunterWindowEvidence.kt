package com.synthesis.engine.xilon

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Geometry of the sampled search and of the fixed ephemeris. These are counts
 * and laboratory diagnostics, not significance, covered exposure time, or FAP.
 */
internal object HunterWindowEvidence {
    data class Resolution(val maxHalfStepTimingDriftMinutes: Double,
                          val phaseBinMinutes: Double, val durationInPhaseBins: Double,
                          val maxHalfStepDriftOverDuration: Double)

    /** For a logarithmic grid the maximum relative excursion to the nearest
     * log grid center is exp(h/2)-1. Holdout extrapolation is NOT included. */
    fun resolution(window: HunterResiduals.Window, discoverySpan: Double,
                   period: Double, durationHours: Double, phaseBins: Int): Resolution? {
        if (!discoverySpan.isFinite() || discoverySpan <= 0 ||
            !window.gridDriftDays.isFinite() || window.gridDriftDays < 0 ||
            period !in window.minimum..window.maximum || durationHours <= 0 ||
            !durationHours.isFinite() || phaseBins <= 0) return null
        val ratio = window.gridDriftDays / discoverySpan
        val halfDriftMinutes = 1440 * window.gridDriftDays / (sqrt(1 + ratio) + 1)
        val binMinutes = 1440 * (period / phaseBins)
        val result = Resolution(halfDriftMinutes,binMinutes,60 * durationHours / binMinutes,
            halfDriftMinutes / (60 * durationHours))
        return result.takeIf { it.durationInPhaseBins.isFinite() && it.maxHalfStepDriftOverDuration.isFinite() }
    }

    data class Sampling(
        val sampledWindows: Int, val singleCenterWindows: Int,
        val atLeastTwoCenters: Int, val bothHalvesSampled: Int,
        val bothHalvesAndAdjacentBaseline: Int, val inWindowCadences: Int,
        val invalidCadences: Int, val duplicateTimes: Int,
    )
    private class Counts(var early: Int = 0, var late: Int = 0,
                         var before: Boolean = false, var after: Boolean = false)
    /** Each adjacent baseline interval is one model half-duration long.
     * Each center is assigned to at most one orbital cycle; duplicated
     * timestamps never count twice. Input must already be chronological. */
    fun sampling(rows: List<RawFitsCadence>, ephemeris: HunterEphemeris,
                 checkActive: () -> Unit = {}): Sampling? {
        val p = ephemeris.periodDays
        val half = ephemeris.durationHours / (48 * p)
        if (!p.isFinite() || p <= 0 || !ephemeris.epochBtjd.isFinite() ||
            !half.isFinite() || half <= 0 || half >= 0.125) return null
        var prev = Double.NEGATIVE_INFINITY
        var duplicates = 0
        var invalid = 0
        var cadenceCount = 0
        val counts = HashMap<Long, Counts>()
        for ((i, row) in rows.withIndex()) {
            if (i % 1024 == 0) checkActive()
            if (!row.btjd.isFinite() || !row.detrendedFlux.isFinite()) {
                invalid++
                continue
            }
            if (row.btjd < prev) return null
            if (row.btjd == prev) { duplicates++; continue }
            prev = row.btjd
            val cycle = (row.btjd - ephemeris.epochBtjd) / p
            if (!cycle.isFinite() || kotlin.math.abs(cycle) >= 4503599627370496.0) return null
            val k = floor(cycle + 0.5).toLong()
            val f = cycle - k
            if (f < -2 * half || f >= 2 * half) continue
            val count = counts.getOrPut(k) { Counts() }
            when {
                f < -half -> count.before = true
                f < 0 -> { count.early++; cadenceCount++ }
                f < half -> { count.late++; cadenceCount++ }
                else -> count.after = true
            }
        }
        var sampled = 0
        var single = 0
        var halves = 0
        var bracketed = 0
        for (c in counts.values) {
            val n = c.early + c.late
            if (n == 0) continue
            sampled++
            if (n == 1) single++
            if (c.early > 0 && c.late > 0) {
                halves++
                if (c.before && c.after) bracketed++
            }
        }
        return Sampling(sampled,single,sampled-single,halves,bracketed,cadenceCount,invalid,duplicates)
    }
}
