package com.synthesis.engine.xilon

// Retain original measured flux/errors only on the already eligible native
// path. Compute the alternate trend on demand after a first-pass A candidate,
// never on every target; the resulting review is not a detection gate.
internal class HunterWotanReviewInput(private var input: Triple<DoubleArray,DoubleArray,DoubleArray>?) {
    private var cached: List<RawFitsCadence>? = null
    fun sweet(period: Double, epoch: Double, durationDays: Double,
              check: () -> Unit): List<HunterSweetReview.Measurement>? {
        check()
        val source = input
        val heap = Runtime.getRuntime()
        val count = source?.first?.size ?: cached?.size ?: return null
        if (heap.maxMemory() - (heap.totalMemory() - heap.freeMemory()) <= count.toLong()*200) return null
        if (source != null) return HunterSweetReview.fit(source.first,source.second,period,epoch,durationDays,check)
        val rows = cached ?: return null
        return HunterSweetReview.fit(DoubleArray(rows.size) { rows[it].btjd },
            DoubleArray(rows.size) { rows[it].rawFlux },period,epoch,durationDays,check)
    }
    fun fixedBoxHarmonic(period: Double, epoch: Double, durationDays: Double,
                         check: () -> Unit): HunterFixedBoxHarmonicReview.Measurement? {
        check()
        val source = input
        val rows = cached
        val count = source?.first?.size ?: rows?.size ?: return null
        val heap = Runtime.getRuntime()
        if (heap.maxMemory() - (heap.totalMemory() - heap.freeMemory()) <= count.toLong()*200) return null
        if (source != null) return HunterFixedBoxHarmonicReview.fit(source.first,source.second,source.third,
            period,epoch,durationDays,check)
        val measured = rows ?: return null
        val times=DoubleArray(count);val flux=DoubleArray(count);val errors=DoubleArray(count)
        for (i in measured.indices) {
            if ((i and 255)==0) check()
            times[i]=measured[i].btjd;flux[i]=measured[i].rawFlux
            errors[i]=measured[i].rawFluxError?.takeIf{it.isFinite()&&it>0}?:return null
        }
        // These are preserved original FITS errors, never reconstructed from detrended errors.
        return HunterFixedBoxHarmonicReview.fit(times,flux,errors,period,epoch,durationDays,check)
    }
    fun flatten(check: () -> Unit): List<RawFitsCadence>? {
        check()
        cached?.let { return it }
        val (times,flux,errors) = input ?: return null
        val heap = Runtime.getRuntime()
        val spare = heap.maxMemory() - (heap.totalMemory() - heap.freeMemory())
        if (spare <= times.size.toLong() * 400L) return null
        check()
        if (times.indices.any { i -> !times[i].isFinite() || !flux[i].isFinite() ||
                !errors[i].isFinite() || errors[i] <= 0 ||
                (i > 0 && times[i] <= times[i - 1]) }) return null
        val trend = WotanBiweight.trend(times,flux,0.5,0.25) { check() }
        if (trend.any { !it.isFinite() || it <= 0.0 }) return null
        val data = times.indices.map { i ->
            if ((i and 127) == 0) check()
            RawFitsCadence(times[i],flux[i],flux[i]/trend[i]-1.0,errors[i]/trend[i],errors[i])
        }.takeIf { rows -> rows.all { it.detrendedFlux.isFinite() &&
            it.fluxError?.let { e -> e.isFinite() && e > 0 } == true } } ?: return null
        cached = data
        input = null
        return data
    }
}
