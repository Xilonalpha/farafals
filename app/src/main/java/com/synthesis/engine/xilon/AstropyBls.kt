package com.synthesis.engine.xilon

/** Direct Astropy 8.0.3 fast likelihood backend, conditional on Hunter trial periods.
 * No global significance or independent discovery follows from reusing A. */
internal object AstropyBls {
    private val loaded by lazy {
        try { System.loadLibrary("astropy_bls"); true } catch (_: UnsatisfiedLinkError) { false }
    }
    private external fun power(data: DoubleArray, period: Double): DoubleArray?
    data class Fit(val period: Double, val epoch: Double, val depth: Double,
        val error: Double, val durationDays: Double, val likelihood: Double, val snr: Double)

    /** One prepared discovery-only series, reusable for checkpointed trial ranks.
     * Held-out flux must never enter this object. */
    class Prepared internal constructor(private val data: DoubleArray, private val origin: Double) {
        fun fit(period: Double, check: () -> Unit = {}): Fit? {
            check()
            if (!period.isFinite() || period <= 0) return null
            val v = power(data, period) ?: return null
            check()
            val t = origin + v[4]
            if (!t.isFinite() || v[1] <= 0 || v[2] <= 0 || v[3] <= 0 || v[3] >= period) return null
            return Fit(period,t,v[1],v[2],v[3],v[6],v[5])
        }
    }

    fun prepare(rows: List<RawFitsCadence>, check: () -> Unit = {}): Prepared? {
        if (!loaded || rows.size < 2 || rows.size > Int.MAX_VALUE/3) return null
        val n = rows.size
        val origin = rows.minOf { it.btjd }
        if (!origin.isFinite()) return null
        val flux = DoubleArray(n) { rows[it].detrendedFlux }
        flux.sort()
        val median = if (n%2 == 1) flux[n/2] else (flux[n/2-1] + flux[n/2])/2
        if (!median.isFinite()) return null
        val data = DoubleArray(3*n)
        rows.forEachIndexed { i,r ->
            if (i%1024 == 0) check()
            val dy = r.fluxError ?: return null
            if (!dy.isFinite() || dy <= 0) return null
            data[i] = r.btjd-origin
            data[i+n] = r.detrendedFlux-median
            data[i+2*n] = 1.0/(dy*dy)
            if (!data[i].isFinite() || !data[i+n].isFinite() ||
                !data[i+2*n].isFinite() || data[i+2*n] <= 0) return null
        }
        check()
        return Prepared(data,origin)
    }

    fun evaluate(rows: List<RawFitsCadence>, periods: List<Double>, check: () -> Unit = {}): List<Fit> {
        if (periods.isEmpty()) return emptyList()
        val prepared = prepare(rows,check) ?: return emptyList()
        return periods.distinct().mapNotNull { prepared.fit(it,check) }
    }
}
