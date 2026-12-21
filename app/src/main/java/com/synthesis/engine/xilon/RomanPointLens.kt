package com.synthesis.engine.xilon

import kotlin.math.*

/** Rectilinear point-source point-lens model; no parallax, finite source or mass inference. */
internal object RomanPointLens {
    data class Sample(val day: Double, val flux: Double, val error: Double)
    data class Fit(val peakDay: Double, val einsteinDays: Double, val impact: Double,
                   val source: Double, val blend: Double, val chi2: Double, val flatChi2: Double)
    data class Residual(val day: Double, val observedFlux: Double, val sigma: Double,
                        val fittedFlux: Double, val normalizedResidual: Double)

    enum class Review { POINT_MODEL_ONLY, SHORT_TIMESCALE_NEEDS_INDEPENDENT_HOST_REVIEW }

    /** 0.1 day is a triage range, not a population boundary or mass determination. */
    fun review(fit: Fit): Review = if (fit.einsteinDays < 0.1)
        Review.SHORT_TIMESCALE_NEEDS_INDEPENDENT_HOST_REVIEW else Review.POINT_MODEL_ONLY

    fun residuals(points: List<Sample>, fit: Fit): List<Residual> = points.sortedBy { it.day }.map { sample ->
        val u = hypot(fit.impact, (sample.day - fit.peakDay) / fit.einsteinDays)
        val a = if (u == Double.POSITIVE_INFINITY) 1.0 else magnification(u)
        val model = fit.source * a + fit.blend
        require(model.isFinite() && sample.error.isFinite() && sample.error > 0 && sample.flux.isFinite())
        Residual(sample.day, sample.flux, sample.error, model, (sample.flux - model) / sample.error)
    }

    fun magnification(u: Double): Double {
        require(u > 0 && u.isFinite())
        val result = if (u >= 1.0) {
            val inverse = 1.0 / u
            val v = inverse * inverse
            (1.0 + 2.0 * v) / sqrt(1.0 + 4.0 * v)
        } else (u * u + 2.0) / (u * hypot(u, 2.0))
        require(result.isFinite())
        return result
    }

    /** Bounded grid + local refinement, not a certificate of a global optimum.
     * Times in one time system; calibrated total flux/errors in common units for one instrument/band.
     * Gaussian independent errors assumed for relative chi-square, not for FAP. */
    fun fit(points: List<Sample>, minDays: Double, maxDays: Double, checkActive: () -> Unit = {}): Fit? {
        require(points.size >= 12 && minDays.isFinite() && maxDays.isFinite() &&
            minDays > 0 && maxDays > minDays)
        var ordered = true
        var previous = Double.NEGATIVE_INFINITY
        points.forEachIndexed { index, sample ->
            if ((index and 1023) == 0) checkActive()
            require(sample.day.isFinite() && sample.flux.isFinite() &&
                sample.error.isFinite() && sample.error > 0.0)
            if (sample.day <= previous) ordered = false
            previous = sample.day
        }
        // Already ordered time series need no copy. Only a reordering of the input
        // is performed otherwise; no decimation or missing data replacement.
        val rows = if (ordered) points else points.sortedBy { it.day }
        val high = java.util.PriorityQueue<IndexedValue<Sample>>(
            compareBy<IndexedValue<Sample>> { it.value.flux }.thenByDescending { it.index })
        var sw = 0.0
        var weightedFlux = 0.0
        fun weight(row: Sample) = 1.0 / row.error.pow(2)
        previous = Double.NEGATIVE_INFINITY
        rows.forEachIndexed { i, row ->
            if ((i and 1023) == 0) checkActive()
            require(previous < row.day)
            previous = row.day
            val w = weight(row)
            sw += w
            weightedFlux += w * row.flux
            if (high.size < 12 || java.lang.Double.compare(row.flux, high.peek().value.flux) > 0) {
                if (high.size == 12) high.remove()
                high.add(IndexedValue(i, row))
            }
        }
        val first = rows.first().day; val last = rows.last().day
        require((last-first).isFinite() && sw.isFinite() && sw > 0)
        val mean = weightedFlux / sw
        var flat = 0.0
        rows.forEachIndexed { i, row ->
            if ((i and 1023) == 0) checkActive()
            flat += weight(row) * (row.flux - mean).pow(2)
        }
        require(flat.isFinite() && mean.isFinite())
        if (flat == 0.0) return null
        fun evaluate(t: Double, te: Double, u: Double): Fit? {
            if (t <= first || t >= last || te !in minDays..maxDays || u !in 0.001..3.0) return null
            fun model(day: Double): Double {
                val x = hypot(u, (day - t) / te)
                return if (x.isInfinite()) 1.0 else magnification(x)
            }
            // Stream the same calibrated rows through three passes. Recompute the
            // model rather than retaining O(n) per-candidate magnifications.
            var sa = 0.0
            rows.forEachIndexed { i, row ->
                if ((i and 1023) == 0) checkActive()
                sa += weight(row) * model(row.day)
            }
            val ma = sa / sw
            var sxx = 0.0; var sxy = 0.0
            rows.forEachIndexed { i, row ->
                if ((i and 1023) == 0) checkActive()
                val x = model(row.day) - ma
                val w = weight(row)
                sxx += w * x * x
                sxy += w * x * (row.flux - mean)
            }
            if(sxx<=0.0) return null
            val freeSource = sxy / sxx
            val freeBlend = mean - freeSource * ma
            if (!freeBlend.isFinite()) return null
            val blend = max(0.0, freeBlend)
            // Calibrated total flux: if the unconstrained optimum has negative
            // blend, solve the weighted slope through the origin at blend=0.
            val fs = if (freeBlend >= 0.0) freeSource
                else (sxy + sw * ma * mean) / (sxx + sw * ma * ma)
            if (!(fs > 0) || !fs.isFinite()) return null
            var chi = 0.0
            rows.forEachIndexed { i, row ->
                if ((i and 1023) == 0) checkActive()
                chi += weight(row) * (row.flux - fs * model(row.day) - blend).pow(2)
            }
            return if(chi.isFinite() && chi<flat) Fit(t,te,u,fs,blend,chi,flat) else null
        }
        var best:Fit?=null
        fun tryFit(t:Double,te:Double,u:Double) {
            checkActive()
            val f=evaluate(t,te,u) ?: return
            if (f.chi2 < (best?.chi2 ?: Double.POSITIVE_INFINITY)) best=f
        }
        val peaks=(high.sortedWith(compareByDescending<IndexedValue<Sample>> { it.value.flux }.thenBy { it.index }).map { it.value.day } +
            (1..16).map { first+(last-first)*it/17.0 }).distinct()
        val logMin=ln(minDays);val logMax=ln(maxDays)
        for(t in peaks) for(i in 0..24)
            for(u in listOf(.02,.07,.15,.3,.5,.75,1.0,1.4,2.0))
                tryFit(t,exp(logMin+(logMax-logMin)*i/24),u)
        for (i in 0..31) {
            val b=best ?: return null
            val factor=0.87.pow(i)
            for (p in -1..1) for (q in -1..1) for (r in -1..1)
                tryFit(b.peakDay+p*b.einsteinDays*.25*factor,
                    b.einsteinDays*exp(q*.3*factor), b.impact*exp(r*.3*factor))
        }
        return best
    }
}
