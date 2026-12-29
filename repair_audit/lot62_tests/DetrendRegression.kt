import kotlin.math.*
data class RawFitsCadence(val btjd:Double,val rawFlux:Double,val detrendedFlux:Double,val fluxError:Double?)
    internal fun detrendLightCurve(
        times: DoubleArray,
        fluxes: DoubleArray,
        fluxErrors: DoubleArray? = null
    ): List<RawFitsCadence> {
        if (times.isEmpty() || times.size != fluxes.size || (fluxErrors != null && fluxErrors.size != times.size)) return emptyList()
        // SYN-093: Sort chronologically and deduplicate identical timestamps BEFORE binning or detrending
        val order = times.indices.sortedBy { times[it] }
        val sortedTimes = ArrayList<Double>(order.size)
        val sortedFluxes = ArrayList<Double>(order.size)
        val sortedErrors = if (fluxErrors != null) ArrayList<Double>(order.size) else null
        var prevT = Double.NaN
        for (idx in order) {
            val t = times[idx]
            if (!t.isFinite() || !fluxes[idx].isFinite()) continue
            if (prevT.isFinite() && abs(t - prevT) < 1e-9) continue
            sortedTimes.add(t)
            sortedFluxes.add(fluxes[idx])
            sortedErrors?.add(fluxErrors!![idx])
            prevT = t
        }
        val n = sortedTimes.size
        if (n == 0) return emptyList()

        // SYN-091: Time-aware binning that NEVER bridges observational gaps (> 0.25 days)
        val targetMax = 3600
        val binnedTimes: DoubleArray
        val binnedFluxes: DoubleArray
        val binnedErrors: DoubleArray?
        if (n > targetMax) {
            val stride = ceil(n.toDouble() / targetMax).toInt().coerceAtLeast(2)
            val gapThresholdDays = 0.25
            val tOut = ArrayList<Double>(targetMax)
            val fOut = ArrayList<Double>(targetMax)
            val eOut = if (sortedErrors != null) ArrayList<Double>(targetMax) else null
            var i = 0
            while (i < n) {
                var sumT = sortedTimes[i]
                var sumF = sortedFluxes[i]
                var sumVar = 0.0
                var validErrCnt = 0
                if (sortedErrors != null && sortedErrors[i].isFinite() && sortedErrors[i] > 0.0) {
                    sumVar += sortedErrors[i] * sortedErrors[i]
                    validErrCnt++
                }
                var cnt = 1
                var j = i + 1
                while (j < n && cnt < stride && (sortedTimes[j] - sortedTimes[j - 1]) <= gapThresholdDays) {
                    sumT += sortedTimes[j]
                    sumF += sortedFluxes[j]
                    if (sortedErrors != null && sortedErrors[j].isFinite() && sortedErrors[j] > 0.0) {
                        sumVar += sortedErrors[j] * sortedErrors[j]
                        validErrCnt++
                    }
                    cnt++
                    j++
                }
                tOut.add(sumT / cnt)
                fOut.add(sumF / cnt)
                if (eOut != null) {
                    eOut.add(if (validErrCnt == cnt && sumVar.isFinite() && sumVar > 0.0) sqrt(sumVar) / cnt else Double.NaN)
                }
                i = j
            }
            binnedTimes = tOut.toDoubleArray()
            binnedFluxes = fOut.toDoubleArray()
            binnedErrors = eOut?.toDoubleArray()
        } else {
            binnedTimes = sortedTimes.toDoubleArray()
            binnedFluxes = sortedFluxes.toDoubleArray()
            binnedErrors = sortedErrors?.toDoubleArray()
        }

        // SYN-092: Use 24-hour (1.0 d) sliding upper-quartile/median window (wider than 18h so 12h transits aren't absorbed)
        val m = binnedTimes.size
        val windowDays = 1.0
        val scratch = DoubleArray(min(m, 512))
        val out = ArrayList<RawFitsCadence>(m)

        var left = 0
        var right = 0
        for (i in 0 until m) {
            val ti = binnedTimes[i]
            while (left < m && binnedTimes[left] < ti - windowDays * 0.5) left++
            while (right < m && binnedTimes[right] <= ti + windowDays * 0.5) right++
            val winSize = (right - left).coerceAtLeast(1)
            val step = max(1, winSize / scratch.size)
            var k = 0
            var j = left
            while (j < right && k < scratch.size) {
                scratch[k++] = binnedFluxes[j]
                j += step
            }
            scratch.sort(0, k)
            val med = when {
                k == 0 -> binnedFluxes[i]
                k % 2 == 1 -> scratch[k / 2]
                else -> scratch[k / 2 - 1] / 2.0 + scratch[k / 2] / 2.0
            }
            if (!med.isFinite() || med <= 0.0) continue
            val norm = (binnedFluxes[i] / med) - 1.0
            val relErr = binnedErrors?.get(i)?.takeIf { it.isFinite() && it > 0.0 }?.div(med)
            // SYN-094: Only clip extreme positive cosmic-ray spikes (> +25%) and non-physical < -100%, preserving deep eclipses!
            if (norm <= 0.25 && norm >= -1.0) {
                out.add(RawFitsCadence(btjd = ti, rawFlux = binnedFluxes[i], detrendedFlux = norm, fluxError = relErr))
            }
        }
        return out
    }


fun main(){
 check(detrendLightCurve(doubleArrayOf(1.0),doubleArrayOf()).isEmpty())
 check(detrendLightCurve(doubleArrayOf(1.0),doubleArrayOf(1.0),doubleArrayOf()).isEmpty())
 val a=detrendLightCurve(doubleArrayOf(1.0,1.1),doubleArrayOf(9.0,11.0)); check(a.size==2 && abs(a[0].detrendedFlux+0.1)<1e-12)
 val t=DoubleArray(3602){it*0.001}; val f=DoubleArray(t.size){100.0}; val e=DoubleArray(t.size){2.0}; e[0]=Double.NaN
 val b=detrendLightCurve(t,f,e); check(b.first().fluxError==null); check(abs(b[1].fluxError!!-sqrt(8.0)/200)<1e-12)
 println("5 checks PASS")
}
