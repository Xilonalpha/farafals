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
        require(points.size in 12..10000 && minDays.isFinite() && maxDays.isFinite() &&
            minDays > 0 && maxDays > minDays)
        val rows=points.sortedBy { it.day }
        require(rows.all { it.day.isFinite() && it.flux.isFinite() && it.error.isFinite() && it.error > 0 })
        require(rows.zipWithNext().all { (a,b) -> a.day < b.day })
        val first=rows.first().day; val last=rows.last().day
        require((last-first).isFinite())
        val w=rows.map { 1.0/it.error.pow(2) }
        val sw=w.sum()
        require(sw.isFinite() && sw > 0)
        val mean=rows.indices.sumOf { w[it]*rows[it].flux } / sw
        val flat=rows.indices.sumOf { w[it]*(rows[it].flux-mean).pow(2) }
        require(flat.isFinite() && mean.isFinite())
        if(flat==0.0) return null
        val a=DoubleArray(rows.size)
        fun evaluate(t:Double, te:Double, u:Double):Fit? {
            if(t<=first || t>=last || te !in minDays..maxDays || u !in 0.001..3.0) return null
            var sa=0.0
            for(i in rows.indices) {
                val x=hypot(u,(rows[i].day-t)/te)
                a[i]=if(x.isInfinite()) 1.0 else magnification(x)
                sa+=w[i]*a[i]
            }
            val ma=sa/sw
            var sxx=0.0; var sxy=0.0
            for(i in rows.indices) {
                val x=a[i]-ma
                sxx+=w[i]*x*x
                sxy+=w[i]*x*(rows[i].flux-mean)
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
            val chi=rows.indices.sumOf { w[it]*(rows[it].flux-fs*a[it]-blend).pow(2) }
            return if(chi.isFinite() && chi<flat) Fit(t,te,u,fs,blend,chi,flat) else null
        }
        var best:Fit?=null
        fun tryFit(t:Double,te:Double,u:Double) {
            checkActive()
            val f=evaluate(t,te,u) ?: return
            if (f.chi2 < (best?.chi2 ?: Double.POSITIVE_INFINITY)) best=f
        }
        val peaks=(rows.sortedByDescending { it.flux }.take(12).map { it.day } +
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
