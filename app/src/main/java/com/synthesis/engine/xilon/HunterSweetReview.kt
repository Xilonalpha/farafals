package com.synthesis.engine.xilon

import kotlin.math.*

/** Source-equivalent amplitude diagnostic adapted from ExoVetter SWEET
 * (spacetelescope/exovetter e752373d025efafd764a2534121ff682e6c4b28c,
 * exovetter/sweet.py and utils.WqedLSF). BSD-3-Clause attribution and
 * redistribution terms: assets/science/exovetter-license.txt.
 * No confidence, FAP, classification, or veto is inferred.
 */
internal object HunterSweetReview {
    data class Measurement(val nominalPeriodDays: Double, val effectiveFitPeriodDays: Double,
                           val amplitudePpm: Double, val residualScaleErrorPpm: Double,
                           val usedRows: Int) {
        val nominalAmplitudeRatio: Double? get() =
            (amplitudePpm/residualScaleErrorPpm).takeIf { it.isFinite() }
    }

    /** Input is original measured flux (not detrended or phase-folded); normalise
     * per product by its median. Reproduce upstream's max(fmod phase) fit period,
     * which differs from the nominal period for incomplete phase coverage. */
    fun fit(time: DoubleArray, flux: DoubleArray, period: Double, epoch: Double,
            durationDays: Double, check: () -> Unit = {}): List<Measurement>? {
        if (time.size != flux.size || time.size < 4 || !period.isFinite() || period <= 0 ||
            !epoch.isFinite() || !durationDays.isFinite() || durationDays <= 0 || durationDays >= period)
            return null
        for (i in time.indices) {
            if ((i and 255) == 0) check()
            if (!time[i].isFinite() || !flux[i].isFinite() || (i > 0 && time[i] <= time[i-1])) return null
        }
        val ordered = flux.sortedArray()
        val median = if (ordered.size % 2 == 0)
            ordered[ordered.size/2-1]/2+ordered[ordered.size/2]/2 else ordered[ordered.size/2]
        if (!median.isFinite() || median <= 0) return null
        val used = IntArray(time.size)
        var n = 0
        var sum = 0.0
        for (i in time.indices) {
            if ((i and 255) == 0) check()
            val nearest = floor((time[i]-epoch)/period+0.5)
            val delta = time[i]-(epoch+nearest*period)
            if (!delta.isFinite()) return null
            if (abs(delta) >= durationDays/2) {
                used[n++] = i
                sum += flux[i]/median-1.0
            }
        }
        if (n < 4 || !sum.isFinite()) return null
        val mean = sum/n
        val y = DoubleArray(n) { flux[used[it]]/median-1.0-mean }
        // Constant weights in WqedLSF cancel from coefficients and residual
        // uncertainty; refuse an unestimable constant series instead of dividing by zero.
        if (y.all { it == y[0] }) return null
        return listOf(period/2,period,period*2).map { nominal ->
            check()
            if (!nominal.isFinite() || nominal <= 0) return null
            val phase = DoubleArray(n) { j -> (time[used[j]]-epoch+nominal)%nominal }
            val effective = phase.maxOrNull() ?: return null
            if (!effective.isFinite() || effective <= 0) return null
            var ss=0.0; var cc=0.0; var sc=0.0; var sy=0.0; var cy=0.0
            for (j in phase.indices) {
                if ((j and 255) == 0) check()
                val angle = 2*PI*phase[j]/effective
                val s=sin(angle); val c=cos(angle)
                ss+=s*s; cc+=c*c; sc+=s*c; sy+=s*y[j]; cy+=c*y[j]
            }
            val determinant = ss*cc-sc*sc
            if (!determinant.isFinite() || determinant <= 1e-12*ss*cc) return null
            val a=(sy*cc-cy*sc)/determinant
            val b=(cy*ss-sy*sc)/determinant
            var sse=0.0
            for (j in phase.indices) {
                if ((j and 255) == 0) check()
                val angle=2*PI*phase[j]/effective
                val r=y[j]-a*sin(angle)-b*cos(angle)
                sse+=r*r
            }
            val amp=hypot(a,b)*1e6
            val error=sqrt(2*sse/(n-2)/n)*1e6
            if (!amp.isFinite() || !error.isFinite() || error <= 0) return null
            Measurement(nominal,effective,amp,error,n)
        }
    }
}
