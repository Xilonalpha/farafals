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

    fun evaluate(rows: List<RawFitsCadence>, periods: List<Double>, check: () -> Unit = {}): List<Fit> {
        if (!loaded || rows.size < 2 || rows.size > Int.MAX_VALUE/3 || periods.isEmpty()) return emptyList()
        val n = rows.size
        val origin = rows.minOf { it.btjd }
        val flux = DoubleArray(n) { rows[it].detrendedFlux }
        flux.sort()
        val median = if (n%2 == 1) flux[n/2] else (flux[n/2-1] + flux[n/2])/2
        val data = DoubleArray(3*n)
        rows.forEachIndexed { i,r ->
            if (i%1024 == 0) check()
            val dy = r.fluxError ?: return emptyList()
            if (!dy.isFinite() || dy <= 0) return emptyList()
            data[i] = r.btjd-origin
            data[i+n] = r.detrendedFlux-median
            data[i+2*n] = 1.0/(dy*dy)
        }
        return periods.distinct().mapNotNull { p ->
            check()
            if (!p.isFinite() || p <= 0) return@mapNotNull null
            val v = power(data,p) ?: return@mapNotNull null
            val t = origin + v[4]
            if (!t.isFinite() || v[1] <= 0 || v[2] <= 0 || v[3] <= 0 || v[3] >= p) return@mapNotNull null
            Fit(p,t,v[1],v[2],v[3],v[6],v[5])
        }
    }
}
