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

    /** Grid-only sensitivity anchored at the frozen epoch, not parameter uncertainty. */
    fun holdoutGridHalfStepDriftMinutes(window: HunterResiduals.Window, discoverySpan: Double,
                                         epochBtjd: Double, firstB: Double, lastB: Double): Double? {
        if (!discoverySpan.isFinite() || discoverySpan <= 0 ||
            !window.gridDriftDays.isFinite() || window.gridDriftDays < 0 ||
            !epochBtjd.isFinite() || !firstB.isFinite() || !lastB.isFinite() || firstB > lastB) return null
        val ratio = window.gridDriftDays / discoverySpan
        val halfRelative = ratio / (sqrt(1 + ratio) + 1)
        return (1440 * halfRelative * maxOf(kotlin.math.abs(firstB - epochBtjd),
            kotlin.math.abs(lastB - epochBtjd))).takeIf { it.isFinite() }
    }

    /** Sector-disjoint conservative condition for catalogue-defined residual masks. */
    fun catalogFitPredatesHoldout(lastFitSector: Int?, firstHoldoutSector: Int): Boolean =
        lastFitSector != null && lastFitSector > 0 && lastFitSector < firstHoldoutSector

    data class Sampling(
        val sampledWindows: Int, val singleCenterWindows: Int,
        val atLeastTwoCenters: Int, val bothHalvesSampled: Int,
        val bothHalvesAndAdjacentBaseline: Int, val inWindowCadences: Int,
        val invalidCadences: Int, val duplicateTimes: Int,
        val conflictingTimestampGroups: Int = 0,
        val bothHalvesAndTwoBaselineCentersOnEachSide: Int = 0,
    )
    private class Counts(var early: Int = 0, var late: Int = 0,
                         var before: Int = 0, var after: Int = 0)
    /** Each adjacent baseline interval is one model half-duration long.
     * Each center is assigned to at most one orbital cycle. Exact duplicate
     * measurements count once; contradictory reps of a timestamp are excluded.
     * This counts centers only, not integrated exposure or detection sensitivity. */
    fun sampling(rows: List<RawFitsCadence>, ephemeris: HunterEphemeris,
                 checkActive: () -> Unit = {}): Sampling? {
        val p = ephemeris.periodDays
        val half = ephemeris.durationHours / (48 * p)
        if (!p.isFinite() || p <= 0 || !ephemeris.epochBtjd.isFinite() ||
            !half.isFinite() || half <= 0 || half >= 0.125) return null
        var duplicates = 0
        var conflicts = 0
        var invalid = 0
        var cadenceCount = 0
        val counts = HashMap<Long, Counts>()
        var candidate: RawFitsCadence? = null
        var conflicting = false
        fun flush(): Boolean {
            val row = candidate ?: return true
            if (conflicting) { conflicts++; return true }
            if (!row.detrendedFlux.isFinite()) return true
            val cycle = (row.btjd - ephemeris.epochBtjd) / p
            if (!cycle.isFinite() || kotlin.math.abs(cycle) >= 4503599627370496.0) return false
            val k = floor(cycle + 0.5).toLong()
            val f = cycle - k
            if (f < -2 * half || f >= 2 * half) return true
            val count = counts.getOrPut(k) { Counts() }
            when {
                f < -half -> count.before++
                f < 0 -> { count.early++; cadenceCount++ }
                f < half -> { count.late++; cadenceCount++ }
                else -> count.after++
            }
            return true
        }
        for ((i, row) in rows.withIndex()) {
            if (i % 1024 == 0) checkActive()
            if (!row.btjd.isFinite()) {
                invalid++
                continue
            }
            if (!row.detrendedFlux.isFinite()) invalid++
            val previous = candidate
            if (previous != null && row.btjd < previous.btjd) return null
            if (previous != null && row.btjd == previous.btjd) {
                duplicates++
                if (row != previous) conflicting = true
            } else {
                if (!flush()) return null
                candidate = row
                conflicting = false
            }
        }
        if (!flush()) return null
        var sampled = 0
        var single = 0
        var halves = 0
        var bracketed = 0
        var bracketedTwice = 0
        for (c in counts.values) {
            val n = c.early + c.late
            if (n == 0) continue
            sampled++
            if (n == 1) single++
            if (c.early > 0 && c.late > 0) {
                halves++
                if (c.before > 0 && c.after > 0) bracketed++
                if (c.before >= 2 && c.after >= 2) bracketedTwice++
            }
        }
        return Sampling(sampled,single,sampled-single,halves,bracketed,cadenceCount,invalid,duplicates,
            conflicts,bracketedTwice)
    }
}
