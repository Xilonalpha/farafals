package com.synthesis.engine.xilon

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Geometry of the sampled search and of the fixed ephemeris. These are counts
 * and laboratory diagnostics, not significance, covered exposure time, or FAP.
 */
internal object HunterWindowEvidence {
    /** A-only observational quality diagnostics; reference durations are
     * reported separately, never used to reject a target or calibrate FAP. */
    const val PRIORITY_REVISION = "A_DISJOINT_BRACKET_CONTRAST_V1"
    data class PriorityDuration(val durationHours: Double, val timeBaselineBlocks: Long,
        val blocksWithAnyCadence: Long, val bracketedBlocks: Long,
        val bracketedInsideCadences: Long, val bracketedBaselineCadences: Long,
        val medianSignedContrastPpm: Double?, val empiricalContrastMadPpm: Double?,
        val medianConditionalWhiteErrorPpm: Double?, val referenceContrastScalePpm: Double?,
        val illustrative100PpmContrastRatio: Double?)
    data class PhotometryPriority(val admittedCadences: Int, val spanDays: Double,
        val weighting: String, val scenarios: List<PriorityDuration>)

    /**
     * Partition the actual A timestamps into disjoint 2D blocks anchored at
     * the first accepted cadence: pre-baseline D/2, in-window D, post D/2.
     * Each bracketed block yields a signed difference of weighted means.
     * Formal error sqrt(1/W_in + 1/W_out) is conditional on independent
     * reported errors, not an empirical covariance or a depth uncertainty
     * under the complete search. The empirical median/MAD describes measured
     * contrasts (including variability, trends or real transits). Brackets
     * mean sampled centers only, not complete exposure coverage. No sqrt(N)
     * pooling assumes the blocks independent. Unobserved gaps are counted
     * without allocating empty blocks. A missing error stays unavailable.
     */
    fun photometryPriority(rows: List<RawFitsCadence>, checkActive: () -> Unit = {}): PhotometryPriority? {
        if(rows.size<2)return null
        val origin=rows.first().btjd
        val span=rows.last().btjd-origin
        if(!origin.isFinite()||!span.isFinite()||span<=0)return null
        var weighted=true
        for((i,r) in rows.withIndex()){
            if((i and 1023)==0)checkActive()
            if(!r.btjd.isFinite()||!r.detrendedFlux.isFinite()||(i>0&&r.btjd<=rows[i-1].btjd))return null
            val err=r.fluxError
            if(err==null||!err.isFinite()||err<=0||!(1/(err*err)).isFinite()||1/(err*err)<=0)weighted=false
        }
        fun median(values:List<Double>):Double?{
            if(values.isEmpty())return null
            val sorted=values.sorted()
            val m=sorted.size/2
            return if(sorted.size%2==1)sorted[m] else sorted[m-1]/2+sorted[m]/2
        }
        data class Mean(var weight:Double=0.0,var mean:Double=0.0,var count:Long=0) {
            fun add(v:Double,w:Double):Boolean{
                val sum=weight+w
                if(!sum.isFinite()||sum<=0)return false
                mean+=(v-mean)*(w/sum)
                weight=sum;count++
                return mean.isFinite()
            }
        }
        val scenarios=mutableListOf<PriorityDuration>()
        for(hours in listOf(1.0,2.0,3.0)){
            checkActive()
            val d=hours/24;val blockWidth=2*d
            val lastIndex=floor(span/blockWidth)
            if(!lastIndex.isFinite()||lastIndex<0||lastIndex>=4503599627370496.0)return null
            val possibleBlocks=lastIndex.toLong()+1
            var previous=-1L;var sampled=0L;var insideCount=0L;var baselineCount=0L
            var pre=Mean();var inside=Mean();var post=Mean();var outside=Mean()
            val contrasts=mutableListOf<Double>();val formalErrors=mutableListOf<Double>()
            fun flush():Boolean{
                if(previous<0)return true
                sampled++
                if(pre.count==0L||inside.count==0L||post.count==0L)return true
                val delta=(outside.mean-inside.mean)*1e6
                if(!delta.isFinite())return false
                contrasts+=delta
                insideCount+=inside.count;baselineCount+=outside.count
                if(weighted){
                    val error=sqrt(1/inside.weight+1/outside.weight)*1e6
                    if(!error.isFinite()||error<=0)return false
                    formalErrors+=error
                }
                return true
            }
            for((i,r) in rows.withIndex()){
                if((i and 1023)==0)checkActive()
                val blockCoordinate=(r.btjd-origin)/blockWidth
                val k=floor(blockCoordinate).toLong()
                if(k!=previous){
                    if(!flush())return null
                    pre=Mean();inside=Mean();post=Mean();outside=Mean();previous=k
                }
                val f=blockCoordinate-k
                val w=if(weighted)1/(r.fluxError!!*r.fluxError!!) else 1.0
                val y=r.detrendedFlux
                val okay=when{
                    f<.25 -> pre.add(y,w)&&outside.add(y,w)
                    f<.75 -> inside.add(y,w)
                    else -> post.add(y,w)&&outside.add(y,w)
                }
                if(!okay)return null
            }
            if(!flush())return null
            val center=median(contrasts)
            val empirical=if(contrasts.size>=2&&center!=null)
                median(contrasts.map{kotlin.math.abs(it-center)})?.times(1.4826)?.takeIf{it.isFinite()} else null
            val white=median(formalErrors)
            // Descriptive conservative scale for this reference duration;
            // this maximum is NOT a statistical bound on correlated noise.
            val scale=if(empirical!=null&&white!=null)maxOf(empirical,white).takeIf{it>0&&it.isFinite()} else null
            scenarios+=PriorityDuration(hours,possibleBlocks,sampled,contrasts.size.toLong(),insideCount,baselineCount,
                center,empirical,white,scale,scale?.let{100/it}?.takeIf{it.isFinite()})
        }
        return PhotometryPriority(rows.size,span,if(weighted)"REPORTED_ERROR_WEIGHTS" else "UNWEIGHTED_MISSING_OR_INVALID_ERRORS",scenarios)
    }

    data class Resolution(val maxHalfStepTimingDriftMinutes: Double,
                          val phaseBinMinutes: Double, val durationInPhaseBins: Double,
                          val maxHalfStepDriftOverDuration: Double)

    /** For a logarithmic grid the maximum relative excursion to the nearest
     * log grid center is exp(h/2)-1. Holdout extrapolation is NOT included. */
    fun resolution(window: HunterResiduals.Window, discoverySpan: Double,
                   period: Double, durationHours: Double, phaseBins: Int): Resolution? {
        if (!discoverySpan.isFinite() || discoverySpan <= 0 ||
            !window.gridDriftDays.isFinite() || window.gridDriftDays < 0 ||
            period !in window.minimum..window.maximum || durationHours <= 0 ||
            !durationHours.isFinite() || phaseBins <= 0) return null
        val ratio = window.gridDriftDays / discoverySpan
        val halfDriftMinutes = 1440 * window.gridDriftDays / (sqrt(1 + ratio) + 1)
        val binMinutes = 1440 * (period / phaseBins)
        val result = Resolution(halfDriftMinutes,binMinutes,60 * durationHours / binMinutes,
            halfDriftMinutes / (60 * durationHours))
        return result.takeIf { it.durationInPhaseBins.isFinite() && it.maxHalfStepDriftOverDuration.isFinite() }
    }

    /** Grid-only sensitivity anchored at the frozen epoch, not parameter uncertainty. */
    fun holdoutGridHalfStepDriftMinutes(window: HunterResiduals.Window, discoverySpan: Double,
                                         epochBtjd: Double, firstB: Double, lastB: Double): Double? {
        if (!discoverySpan.isFinite() || discoverySpan <= 0 ||
            !window.gridDriftDays.isFinite() || window.gridDriftDays < 0 ||
            !epochBtjd.isFinite() || !firstB.isFinite() || !lastB.isFinite() || firstB > lastB) return null
        val ratio = window.gridDriftDays / discoverySpan
        val halfRelative = ratio / (sqrt(1 + ratio) + 1)
        return (1440 * halfRelative * maxOf(kotlin.math.abs(firstB - epochBtjd),
            kotlin.math.abs(lastB - epochBtjd))).takeIf { it.isFinite() }
    }

    /** Sector-disjoint conservative condition for catalogue-defined residual masks. */
    fun catalogFitPredatesHoldout(lastFitSector: Int?, firstHoldoutSector: Int): Boolean =
        lastFitSector != null && lastFitSector > 0 && lastFitSector < firstHoldoutSector

    data class Sampling(
        val sampledWindows: Int, val singleCenterWindows: Int,
        val atLeastTwoCenters: Int, val bothHalvesSampled: Int,
        val bothHalvesAndAdjacentBaseline: Int, val inWindowCadences: Int,
        val invalidCadences: Int, val duplicateTimes: Int,
        val conflictingTimestampGroups: Int = 0,
        val bothHalvesAndTwoBaselineCentersOnEachSide: Int = 0,
    )
    private class Counts(var early: Int = 0, var late: Int = 0,
                         var before: Int = 0, var after: Int = 0)
    /** Each adjacent baseline interval is one model half-duration long.
     * Each center is assigned to at most one orbital cycle. Exact duplicate
     * measurements count once; contradictory reps of a timestamp are excluded.
     * This counts centers only, not integrated exposure or detection sensitivity. */
    fun sampling(rows: List<RawFitsCadence>, ephemeris: HunterEphemeris,
                 checkActive: () -> Unit = {}): Sampling? {
        val p = ephemeris.periodDays
        val half = ephemeris.durationHours / (48 * p)
        if (!p.isFinite() || p <= 0 || !ephemeris.epochBtjd.isFinite() ||
            !half.isFinite() || half <= 0 || half >= 0.125) return null
        var duplicates = 0
        var conflicts = 0
        var invalid = 0
        var cadenceCount = 0
        val counts = HashMap<Long, Counts>()
        var candidate: RawFitsCadence? = null
        var conflicting = false
        fun flush(): Boolean {
            val row = candidate ?: return true
            if (conflicting) { conflicts++; return true }
            if (!row.detrendedFlux.isFinite()) return true
            val cycle = (row.btjd - ephemeris.epochBtjd) / p
            if (!cycle.isFinite() || kotlin.math.abs(cycle) >= 4503599627370496.0) return false
            val k = floor(cycle + 0.5).toLong()
            val f = cycle - k
            if (f < -2 * half || f >= 2 * half) return true
            val count = counts.getOrPut(k) { Counts() }
            when {
                f < -half -> count.before++
                f < 0 -> { count.early++; cadenceCount++ }
                f < half -> { count.late++; cadenceCount++ }
                else -> count.after++
            }
            return true
        }
        for ((i, row) in rows.withIndex()) {
            if (i % 1024 == 0) checkActive()
            if (!row.btjd.isFinite()) {
                invalid++
                continue
            }
            if (!row.detrendedFlux.isFinite()) invalid++
            val previous = candidate
            if (previous != null && row.btjd < previous.btjd) return null
            if (previous != null && row.btjd == previous.btjd) {
                duplicates++
                if (row != previous) conflicting = true
            } else {
                if (!flush()) return null
                candidate = row
                conflicting = false
            }
        }
        if (!flush()) return null
        var sampled = 0
        var single = 0
        var halves = 0
        var bracketed = 0
        var bracketedTwice = 0
        for (c in counts.values) {
            val n = c.early + c.late
            if (n == 0) continue
            sampled++
            if (n == 1) single++
            if (c.early > 0 && c.late > 0) {
                halves++
                if (c.before > 0 && c.after > 0) bracketed++
                if (c.before >= 2 && c.after >= 2) bracketedTwice++
            }
        }
        return Sampling(sampled,single,sampled-single,halves,bracketed,cadenceCount,invalid,duplicates,
            conflicts,bracketedTwice)
    }
}
