package com.synthesis.engine.xilon
import kotlin.math.*
internal fun replay(cadences:List<RawFitsCadence>,minPeriodDays:Double,maxPeriodDays:Double,nPeriods:Int,nBins:Int,maxWidthBins:Int,
    accept:(Int,Double,Double,Int,Int,Boolean,Int,Int,Int,Double,Double)->Unit) {
    val n=cadences.size
        val t0Ref = cadences.first().btjd
        val times = DoubleArray(n) { cadences[it].btjd - t0Ref }
        val baseline = (times.last() - times.first()).coerceAtLeast(0.1)
        val fluxes = DoubleArray(n) { cadences[it].detrendedFlux }
        val hasWeights = cadences.count { it.fluxError != null && it.fluxError.isFinite() && it.fluxError > 0.0 } == n
        val weights = DoubleArray(n) { i ->
            val e = cadences[i].fluxError
            if (hasWeights && e != null && e.isFinite() && e > 0.0) 1.0 / (e * e) else 1.0
        }
        val totalWeight = weights.sum()
        if (!totalWeight.isFinite() || totalWeight <= 0.0 || weights.any { !it.isFinite() || it <= 0.0 }) {
            error("INVALID_REPLAY_INPUT")
        }
        val meanFlux = (0 until n).sumOf { weights[it] * fluxes[it] } / totalWeight
        if (!meanFlux.isFinite() || !((cadences.last().btjd - t0Ref) / minPeriodDays).isFinite()) {
            error("INVALID_REPLAY_INPUT")
        }
        val centered = DoubleArray(n) { fluxes[it] - meanFlux }
        if (centered.any { !it.isFinite() }) {
            error("INVALID_REPLAY_INPUT")
        }


        check(fluxes.maxOrNull()!!-fluxes.minOrNull()!!>1e-9)
        for(i in 0 until n)centered[i]*=weights[i]
        val logStep=(ln(maxPeriodDays)-ln(minPeriodDays))/(nPeriods-1)
        val binWeightSum=DoubleArray(nBins);val binWeightedFluxSum=DoubleArray(nBins);val binCount=IntArray(nBins)
        fun periodAt(index:Int):Double=when(index){0->maxPeriodDays;nPeriods-1->minPeriodDays;else->maxPeriodDays*kotlin.math.exp(-index*logStep)}
        val start=0;val stop=nPeriods;val minWidthBins=1
        val fixedTrialOnly=false;val recordWindowCounts=true
        var fixedEstimableWindows=0;var fixedNonrepresentableWindows=0
        fun checkActive(){}
        for (pIdx in start until stop) {
            if ((pIdx and 63) == 0) checkActive()
            val period = periodAt(pIdx)
            val freq = 1.0 / period
            var periodFiniteWindows = 0
            var periodNonrepresentableWindows = 0
            var periodArithmeticInvalid = false
            var positive=0;var negative=0;var zero=0;var negMaximum=0.0;var posMaximum=0.0

            binWeightSum.fill(0.0)
            binWeightedFluxSum.fill(0.0)
            binCount.fill(0)

            for (i in 0 until n) {
                // All admitted times are nonnegative offsets from the first
                // cadence and freq is positive. For finite cycles this is the
                // exact fractional part, identical to remainder by 1.0; floor
                // avoids a general floating-point remainder on every cadence.
                val cycles = times[i] * freq
                val ph = cycles - floor(cycles)
                if (recordWindowCounts && (!cycles.isFinite() || !ph.isFinite())) periodArithmeticInvalid = true
                val b = (ph * nBins).toInt().coerceIn(0, nBins - 1)
                binWeightSum[b] += weights[i]
                binWeightedFluxSum[b] += centered[i]
                binCount[b]++
            }

            var periodBestSr = 0.0
            var periodBestStart = 0
            var periodBestWidth = 1
            var periodBestDepth = 0.0

            for (start in 0 until nBins) {
                var sSum = 0.0
                var rWeight = 0.0
                var rCnt = 0
                for (w in 1..maxWidthBins) {
                    val b = (start + w - 1) and (nBins - 1)
                    sSum += binWeightedFluxSum[b]
                    rWeight += binWeightSum[b]
                    rCnt += binCount[b]
                    // Count is monotone as this box grows. Once the outside
                    // baseline fails its original minimum count, every larger
                    // width fails it too. Empty extensions have identical
                    // membership/score, and strict first-maximum ties retain
                    // the earlier width. No distinct trial is discarded.
                    if (rCnt >= n - 4) break
                    if (binCount[b] == 0 || w < minWidthBins || rCnt < 4) continue
                    // Count existing fixed-trial windows for receipt semantics
                    // before the sign filter. No change to score, tie or gates.
                    if (fixedTrialOnly || recordWindowCounts) {
                        val fraction = rWeight / totalWeight
                        if (fraction.isFinite() && fraction > 1e-6 && fraction < 1.0 - 1e-6) {
                            val normalized = sSum / totalWeight
                            val statistic = sqrt((normalized * normalized) / (fraction * (1.0 - fraction)))
                            val finite = sSum.isFinite() && statistic.isFinite()
                            if (fixedTrialOnly) {
                                if (finite) fixedEstimableWindows++ else fixedNonrepresentableWindows++
                            }
                            if (recordWindowCounts) {
                                if (finite) periodFiniteWindows++ else periodNonrepresentableWindows++
                                if(finite) {
                                    if(sSum<0){positive++;posMaximum=maxOf(posMaximum,statistic)}
                                    else if(sSum>0){negative++;negMaximum=maxOf(negMaximum,statistic)}
                                    else zero++
                                }
                            }
                        } else if (recordWindowCounts && !fraction.isFinite()) periodArithmeticInvalid = true
                    }
                    if (sSum >= 0.0) continue
                    val rFrac = rWeight / totalWeight
                    if (rFrac <= 1e-6 || rFrac >= 1.0 - 1e-6) continue
                    val sNorm = sSum / totalWeight
                    val sr = sqrt((sNorm * sNorm) / (rFrac * (1.0 - rFrac)))
                    if (sr.isFinite() && sr > periodBestSr) {
                        val inMean = sSum / rWeight
                        val outMean = -sSum / (totalWeight - rWeight)
                        val refFlux = 1.0 + meanFlux + outMean
                        val depth = (outMean - inMean) / refFlux
                        if (recordWindowCounts && (!inMean.isFinite() || !outMean.isFinite() ||
                                !refFlux.isFinite() || !depth.isFinite())) periodArithmeticInvalid = true
                        if (refFlux <= 0.0 || !depth.isFinite() || depth <= 0.0 || depth >= 1.0) continue
                        periodBestSr = sr
                        periodBestStart = start
                        periodBestWidth = w
                        periodBestDepth = depth
                    }
                }
            }

            accept(pIdx,period,periodBestSr,periodFiniteWindows,periodNonrepresentableWindows,periodArithmeticInvalid,positive,negative,zero,posMaximum,negMaximum)
        }
}
