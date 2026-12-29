package com.synthesis.engine.xilon

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.round

/** Evidence observer only: each original call retains its own phase and series. */
internal interface HunterGateVisitObserver {
    fun retain(route:String,phase:Int,value:HunterGateWindowMeasurement)
    fun complete(route:String,rows:List<RawFitsCadence>,epoch:Double,result:SectorCheck)
}

internal object HunterResiduals {
    // Bound the total grid work, not the number of transits removed. A work unit
    // is one cadence fold or one phase-bin/width evaluation in the BLS search.
    internal const val MAX_GRID_WORK = 120_000_000L
    internal const val MULTI_GRID_WORK = 420_000_000L
    internal const val MIN_PERIOD_DAYS = .6
    internal const val SHORT_MIN_PERIOD_DAYS = .35
    private const val LEGACY_GRID_POINTS = 4096
    internal const val HARD_GRID_POINTS = 65536
    // Conservative span-wide grid drift envelopes, not a FAP or completeness guarantee.
    private const val MAX_GRID_STEP_DRIFT_DAYS = .075
    private const val SHORT_GRID_STEP_DRIFT_DAYS = .01

    data class Window(val minimum: Double, val maximum: Double, val gridPoints: Int,
        val events: Int, val gridDriftDays: Double, val requiredGridPoints: Double = gridPoints.toDouble()) {
        fun gridWork(rows: Int, resolution: HunterBlsResolution = HunterBlsResolution.STANDARD): Long =
            gridPoints.toLong() * (rows.toLong() + resolution.phaseBins * resolution.maxWidthBins)
    }

    // Independent review grid. Preserve the existing spectrum and its SDE normalization.
    fun ultraWindow(spanA: Double, spanB: Double, pass: Int): Window? =
        plan(spanA, spanB, pass, .20, SHORT_MIN_PERIOD_DAYS, .005)

    /**
     * Nested logarithmic grid: every standard trial is retained mathematically,
     * plus its geometric midpoint. The nearest-grid timing error and phase
     * bin width are halved, without narrowing the period interval or changing
     * the duty-cycle envelope. This is a separate A-only review, not another
     * independent observation or a calibrated extension of the legacy SDE.
     */
    fun halfCellReviewWindow(standard: Window, spanA: Double): Window? {
        if (standard.gridPoints < 2 || !spanA.isFinite() || spanA <= 0 ||
            !standard.requiredGridPoints.isFinite() ||
            standard.requiredGridPoints > Int.MAX_VALUE.toDouble()) return null
        val required = 2L * (standard.gridPoints - 1L) + 1L
        if (required > Int.MAX_VALUE) return null
        val spanLog = ln(standard.maximum) - ln(standard.minimum)
        if (!spanLog.isFinite() || spanLog <= 0) return null
        return standard.copy(gridPoints = required.toInt(),
            gridDriftDays = spanA * expm1(spanLog / (required - 1L)),
            requiredGridPoints = required.toDouble())
    }

    /** At least N centers must fit in each group. Gaps do not count as coverage. */
    fun periodWindow(spanA: Double, spanB: Double, pass: Int, shortBand: Boolean = false): Window? =
        if (shortBand) plan(spanA, spanB, pass, SHORT_MIN_PERIOD_DAYS, MIN_PERIOD_DAYS, SHORT_GRID_STEP_DRIFT_DAYS)
        else plan(spanA, spanB, pass, MIN_PERIOD_DAYS, Double.POSITIVE_INFINITY, MAX_GRID_STEP_DRIFT_DAYS)

    private fun plan(spanA: Double, spanB: Double, pass: Int, min: Double, upper: Double, driftLimit: Double): Window? {
        if (!spanA.isFinite() || !spanB.isFinite() || spanA <= 0 || spanB <= 0) return null
        val events = requiredEvents(pass)
        val max = minOf(minOf(spanA, spanB) / (events - 1), upper)
        if (!max.isFinite() || max <= min) return null
        val spanLog = ln(max) - ln(min)
        val standard = (ceil(spanLog * spanA / .025) + 1.0).coerceIn(220.0, LEGACY_GRID_POINTS.toDouble())
        val required = ceil(spanLog / ln1p(driftLimit / spanA)) + 1.0
        val exact = maxOf(standard, required)
        // Reject unrepresentable plans. Never quietly reduce period coverage/resolution.
        val points = exact.coerceAtMost(Int.MAX_VALUE.toDouble()).toInt()
        return Window(min, max, points, events, spanA * expm1(spanLog / (points - 1)), exact)
    }

    internal class SearchBudget(private val limit: Long = MAX_GRID_WORK) {
        var spent: Long = 0
            private set
        fun reserve(rows: Int, window: Window): Boolean = reservePoints(rows, window.gridPoints)

        /** Legacy callers in replay diagnostics use the historical capped grid. */
        fun reserve(rows: Int, baselineDays: Double, minimum: Double, maximum: Double): Boolean {
            if (!baselineDays.isFinite() || baselineDays <= 0 || !minimum.isFinite() ||
                !maximum.isFinite() || minimum <= 0 || maximum <= minimum) return false
            val grid = (ceil((ln(maximum) - ln(minimum)) * baselineDays / 0.025) + 1)
                .coerceIn(220.0, LEGACY_GRID_POINTS.toDouble()).toInt()
            return reservePoints(rows, grid)
        }

        private fun reservePoints(rows: Int, grid: Int): Boolean {
            if (grid !in 2..HARD_GRID_POINTS || rows < MIN_RETAINED) return false
            val cost = grid * (rows.toLong() + HUNTER_BLS_PHASE_BINS * 25)
            if (cost > limit - spent) return false
            spent += cost
            return true
        }
    }

    /** If the fitted peak is an alias, mask the identified physical period only. */
    fun knownTransitMask(local: HunterEphemeris, archive: HunterEphemeris, match: HunterTceMatch): HunterEphemeris {
        require(local.tic == archive.tic)
        return if (match.multiplier == 1) archive.copy(durationHours = minOf(
            maxOf(local.durationHours, archive.durationHours) + 24 * match.maximumPhaseErrorDays,
            archive.periodDays * 3,
        )) else archive
    }

    /** Coverage by predicted cycle, in the same cadence units as held-out checks. */
    fun transitCoverage(rows: List<RawFitsCadence>, ephemeris: HunterEphemeris): Map<Long, Int> =
        rows.asSequence().mapNotNull { row ->
            val t = (row.btjd - ephemeris.epochBtjd) / ephemeris.periodDays
            val epoch = round(t)
            val half = ephemeris.durationHours / (48 * ephemeris.periodDays)
            if (t.isFinite() && t - epoch >= -half && t - epoch < half) epoch.toLong() else null
        }.groupingBy { it }.eachCount().filterValues { it >= 2 }

    const val MIN_DEPTH_PPM = 0.0
    const val SHALLOW_SIGNAL_REFERENCE_PPM = 100.0
    // A positive source flux must remain; align with the review/export domain.
    const val MAX_DEPTH_PPM = 1_000_000.0
    const val DEEP_SIGNAL_REFERENCE_PPM = 30_000.0
    enum class DepthGate { WITHIN, BELOW_RANGE, ABOVE_RANGE, INVALID }
    fun depthGate(ppm: Double): DepthGate = when {
        !ppm.isFinite() || ppm <= 0.0 -> DepthGate.INVALID
        ppm >= MAX_DEPTH_PPM -> DepthGate.ABOVE_RANGE
        else -> DepthGate.WITHIN
    }

    /** Evidence label only: depth does not establish a planet or an eclipsing binary. */
    fun depthEvidence(ppm: Double): String = when {
        depthGate(ppm) != DepthGate.WITHIN -> "OUTSIDE_DEPTH_GATE"
        ppm > DEEP_SIGNAL_REFERENCE_PPM -> "DEEP_FITTED_SIGNAL_NOT_PLANET_CONFIRMATION"
        ppm < SHALLOW_SIGNAL_REFERENCE_PPM -> "SHALLOW_FITTED_SIGNAL_NOT_PLANET_CONFIRMATION"
        else -> "WITHIN_DEPTH_GATE_NOT_PLANET_CONFIRMATION"
    }

    private const val MIN_RETAINED = 200
    const val MIN_RETAINED_FRACTION = 0.65
    enum class ResidualGate { WITHIN, FEW_CADENCES, LOW_RETENTION, NO_REMOVAL, SHORT_SPAN, NO_PROGRESS }

    fun residualGate(next: List<RawFitsCadence>, prev: List<RawFitsCadence>, originalSize: Int): ResidualGate =
        residualGateFromOperands(next.size,prev.size,originalSize,
            if(next.isEmpty())null else next.last().btjd-next.first().btjd)

    /** Same ordered gates, with actual scalar operands usable for research readback. */
    fun residualGateFromOperands(nextSize:Int,previousSize:Int,originalSize:Int,spanDays:Double?):ResidualGate = when {
        nextSize < MIN_RETAINED -> ResidualGate.FEW_CADENCES
        nextSize < MIN_RETAINED_FRACTION * originalSize -> ResidualGate.LOW_RETENTION
        nextSize >= originalSize -> ResidualGate.NO_REMOVAL
        !(spanDays!=null && spanDays>3) -> ResidualGate.SHORT_SPAN
        previousSize-nextSize<2 -> ResidualGate.NO_PROGRESS
        else -> ResidualGate.WITHIN
    }

    fun progresses(next: List<RawFitsCadence>, prev: List<RawFitsCadence>, originalSize: Int): Boolean =
        residualGate(next, prev, originalSize) == ResidualGate.WITHIN

    /**
     * Remove observations, not fitted flux. Identical windows are propagated from
     * the frozen A ephemeris and archive matches to both sectors. No B phase tuning.
     * Full duration as half-width provides a margin around ingress and egress.
     */
    fun apply(rows: List<RawFitsCadence>, masks: List<HunterEphemeris>): List<RawFitsCadence> =
        apply(rows,masks,{})

    /** Same exact masking predicate/order, with cancellation for source replay. */
    private fun matchesMask(row:RawFitsCadence,e:HunterEphemeris):Boolean {
        val t=row.btjd-e.epochBtjd
        return abs(t-round(t/e.periodDays)*e.periodDays)<=minOf(e.durationHours/24,e.periodDays/8)
    }

    fun apply(rows:List<RawFitsCadence>,masks:List<HunterEphemeris>,checkActive:()->Unit):List<RawFitsCadence> =
        rows.filterIndexed { index,row ->
            if((index and 2047)==0)checkActive()
            masks.none { e -> matchesMask(row,e) }
        }.also{checkActive()}

    /** Actual first matching mask index (or -1): same short-circuit order, no new mask. */
    fun apply(rows:List<RawFitsCadence>,masks:List<HunterEphemeris>,checkActive:()->Unit,
        retain:((Int,RawFitsCadence,Int)->Unit)?):List<RawFitsCadence> {
        if(retain==null)return apply(rows,masks,checkActive)
        return rows.filterIndexed { index,row ->
            if((index and 2047)==0)checkActive()
            val first=masks.indexOfFirst { e -> matchesMask(row,e) }
            retain(index,row,first)
            first<0
        }.also{checkActive()}
    }

    fun usable(residual: List<RawFitsCadence>, originalSize: Int): Boolean =
        residual.size >= MIN_RETAINED && residual.size >= MIN_RETAINED_FRACTION * originalSize &&
            residual.size < originalSize && residual.last().btjd - residual.first().btjd > 3

    fun requiredEvents(pass: Int): Int = if (pass == 1) 3 else 4
    fun coveragePass(pass: Int, covered: Int): Boolean = covered >= requiredEvents(pass)

    fun passesRepeat(pass: Int, held: SectorCheck): Boolean =
        PlanetHunterPolicy.repeatPass(held.status, held.covered, held.supported, held.hasControlCoverage, held.control) &&
            coveragePass(pass, held.covered)

    /**
     * Fixed temporal split, no retiming/period tuning in B. This is a conservative
     * robustness gate for repeated searches, not an independence or FAP claim.
     */
    fun splitHoldout(rows: List<RawFitsCadence>, ephemeris: HunterEphemeris, depth: Double): List<SectorCheck> =
        splitHoldout(rows,ephemeris,depth,null)

    fun splitHoldout(rows: List<RawFitsCadence>, ephemeris: HunterEphemeris, depth: Double,
        observer:HunterGateVisitObserver?): List<SectorCheck> {
        if (rows.size < MIN_RETAINED) return emptyList()
        val (left, right) = splitRowsWithoutSharedWindows(rows, ephemeris) ?: return emptyList()
        return listOf(left, right).mapIndexed { index,part ->
            val route=if(index==0)"B_SPLIT_LEFT" else "B_SPLIT_RIGHT"
            predictSector(part, ephemeris.epochBtjd, ephemeris.periodDays, ephemeris.durationHours, depth,
                observer?.let { o -> { phase,value -> o.retain(route,phase,value) } })
                .also { observer?.complete(route,part,ephemeris.epochBtjd,it) }
        }
    }

    /** Never count one boundary-straddling transit or quarter-phase control in both halves. */
    fun splitRowsWithoutSharedWindows(
        rows: List<RawFitsCadence>, ephemeris: HunterEphemeris,
    ): Pair<List<RawFitsCadence>, List<RawFitsCadence>>? {
        if (rows.isEmpty()) return null
        val start = rows.first().btjd
        val end = rows.last().btjd
        val period = ephemeris.periodDays
        val half = ephemeris.durationHours / (48.0 * period)
        if (!start.isFinite() || !end.isFinite() || end <= start ||
            !period.isFinite() || period <= 0.0 || !half.isFinite() || half <= 0.0 || half >= 0.125 ||
            !ephemeris.epochBtjd.isFinite() ||
            rows.indices.any { i -> !rows[i].btjd.isFinite() || (i > 0 && rows[i].btjd <= rows[i - 1].btjd) }
        ) return null
        val middle = start + (end - start) / 2
        val splitCycle = (middle - ephemeris.epochBtjd) / period
        if (!splitCycle.isFinite() || abs(splitCycle) >= 4503599627370496.0) return null
        val closestWindow = round(splitCycle * 4.0) / 4.0
        if (abs(splitCycle - closestWindow) >= half) return rows.partition { it.btjd < middle }
        val remaining = rows.filter { abs((it.btjd - ephemeris.epochBtjd) / period - closestWindow) >= half }
        return remaining.partition { it.btjd < middle }
    }

    fun passesSplit(checks: List<SectorCheck>): Boolean = checks.size == 2 && checks.all {
        PlanetHunterPolicy.repeatPass(it.status, it.covered, it.supported, it.hasControlCoverage, it.control) ||
            (it.status == "REPEATED" && it.covered == 2 && it.supported == 2 && it.hasControlCoverage && it.control == 0)
    }

    fun minimumSde(pass: Int): Double = if (pass == 1) 6.0 else 7.0

    fun canMask(matchedKnownSignal: Boolean, independentlyVerified: Boolean): Boolean =
        matchedKnownSignal || independentlyVerified

    /** v2 could advance after exhausting a work budget: replay rather than inherit that cursor. */
    fun checkpointScope(pair: HunterSectorPair): String = "scope_multiplanet_durable_v3_${pair.name}_"

    fun previousCheckpointScopes(pair: HunterSectorPair): List<String> =
        listOf("scope_${pair.name}_", "scope_multiplanet_wide_v2_${pair.name}_", checkpointScope(pair))

    data class ReplayProgress(val cohortSize: Int, val finished: Int)

    /** Old cursor identifies an exact cohort only with byte-identical catalogues. */
    fun replayProgress(eligible: List<Long>, legacyCursor: Long, newCursor: Long): ReplayProgress {
        // The roster is sorted and unique; count endpoints without scanning it per target.
        fun upperBound(tic: Long): Int {
            val i = eligible.binarySearch(tic)
            return if (i >= 0) i + 1 else -i - 1
        }
        val cohort = upperBound(legacyCursor)
        return ReplayProgress(cohort, minOf(cohort, upperBound(newCursor)))
    }

    fun resumeCursor(savedDigest: String?, currentDigest: String, savedCursor: Long): Long =
        if (savedDigest == currentDigest) savedCursor.coerceAtLeast(0) else 0L
}
