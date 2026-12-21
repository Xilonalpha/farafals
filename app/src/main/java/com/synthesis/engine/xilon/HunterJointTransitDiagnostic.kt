package com.synthesis.engine.xilon

import kotlin.math.abs
import kotlin.math.sqrt

/** Fixed-ephemeris, exploratory two-template diagnostic; never a discovery/FAP gate. */
internal object HunterJointTransitDiagnostic {
    data class FixedTransit(val period: Double, val epoch: Double, val durationDays: Double) {
        init {
            require(period.isFinite() && epoch.isFinite() && durationDays.isFinite())
            require(period > 0.0 && durationDays > 0.0 && durationDays < period / 2)
        }

        /**
         * Exact piecewise-linear average of the trapezoid for a uniform exposure
         * window. The trapezoid itself is not a limb-darkened transit model.
         */
        fun exposureProfile(time: Double, exposureDays: Double): Double {
            val offset = time - epoch
            require(offset.isFinite() && exposureDays.isFinite() && exposureDays > 0 && exposureDays < period / 2)
            val center = Math.IEEEremainder(offset, period)
            val outer = durationDays / 2
            val ramp = .15 * durationDays
            require(ramp > 0.0)
            val inner = outer - ramp
            // The neighboring period cannot intersect this exposure: duration
            // and exposure are each strictly shorter than half a period.
            fun piece(left: Double, right: Double, height: (Double) -> Double): Double {
                val lo = maxOf(-.5, (left-center)/exposureDays)
                val hi = minOf(.5, (right-center)/exposureDays)
                if (hi <= lo) return 0.0
                return (hi-lo) * height((lo+hi)/2).coerceIn(0.0,1.0)
            }
            return (
                piece(-outer, -inner) { ((center + outer) + it * exposureDays) / ramp } +
                piece(-inner, inner) { 1.0 } +
                piece(inner, outer) { ((outer - center) - it * exposureDays) / ramp }
            ).coerceIn(0.0,1.0)
        }

        fun intersects(time: Double, exposureDays: Double): Boolean =
            abs(Math.IEEEremainder(time - epoch,period)) <= (durationDays + exposureDays) / 2
    }

    data class Sample(val time: Double, val relativeFlux: Double, val weight: Double)
    data class Fit(val intercept: Double, val primaryDepth: Double?, val secondaryDepth: Double,
                   val secondaryInformation: Double, val overlapRows: Long, val rows: Long)

    /**
     * One-pass centered weighted least-squares. Outputs may be negative;
     * this is a fit and a design-information measure, not a significance.
     * For the masked comparison, omit exposure windows intersecting primary.
     * A rank-deficient or numerically singular experiment has no estimate.
     */
    fun fit(
        samples: Sequence<Sample>, primary: FixedTransit, secondary: FixedTransit,
        exposureDays: Double, maskDominant: Boolean, checkCancelled: () -> Unit = {},
    ): Fit? {
        require(exposureDays.isFinite() && exposureDays > 0 &&
            exposureDays < minOf(primary.period,secondary.period) / 2)
        checkCancelled()
        var n = 0L
        var overlap = 0L
        var total = 0.0
        var mx = 0.0; var mz = 0.0; var my = 0.0
        var xx = 0.0; var zz = 0.0; var xz = 0.0; var xy = 0.0; var zy = 0.0
        var visited = 0L
        var last = Double.NEGATIVE_INFINITY
        for (row in samples) {
            if (++visited % 256 == 0L) checkCancelled()
            require(row.time.isFinite() && row.time > last &&
                (row.time - primary.epoch).isFinite() && row.relativeFlux.isFinite() && row.weight.isFinite() && row.weight > 0.0)
            last = row.time
            val intersects = primary.intersects(row.time, exposureDays)
            if (maskDominant && intersects) continue
            val x = if (maskDominant) 0.0 else primary.exposureProfile(row.time, exposureDays)
            val z = secondary.exposureProfile(row.time, exposureDays)
            if (intersects && z > 0.0) overlap++
            val sum = total + row.weight
            if (!sum.isFinite()) return null
            val f = row.weight / sum
            // Welford covariance update using the old centered differences and
            // the fraction of total precision contributed by the arriving row.
            val k = total * f
            val dx = x - mx; val dz = z - mz; val dy = row.relativeFlux - my
            xx += k * dx * dx; zz += k * dz * dz; xz += k * dx * dz
            xy += k * dx * dy; zy += k * dz * dy
            mx += f * dx; mz += f * dz; my += f * dy
            total = sum
            n++
        }
        checkCancelled()
        if (n < 4 || zz <= 0.0 || !zz.isFinite()) return null
        val scale = if (maskDominant) 0.0 else {
            if (xx <= 0.0 || !xx.isFinite()) return null
            xz / sqrt(xx) / sqrt(zz)
        }
        val remaining = 1.0 - scale * scale
        // Floating-point conditioning guard, not an observational threshold.
        if (!remaining.isFinite() || remaining <= 64 * Math.ulp(1.0)) return null
        val info = zz * remaining
        if (!info.isFinite() || info <= 0.0) return null
        val b = if (maskDominant) zy / info else (zy - xz / xx * xy) / info
        val a = if (maskDominant) null else (xy - xz * b) / xx
        val intercept = my - (a ?: 0.0) * mx - b * mz
        if (!b.isFinite() || a?.isFinite() == false || !intercept.isFinite()) return null
        return Fit(intercept,a?.let { -it },-b,info,overlap,n)
    }
}
