package com.synthesis.engine.xilon

import kotlin.math.*

internal data class HunterShadowBox(val periodDays: Double, val midTransitBtjd: Double, val durationDays: Double,
                                    val commonDepth: Double, val improvement: Double)
internal data class HunterShadowSearch(val state: String, val trialPeriods: Int = 0,
    val best: HunterShadowBox? = null, val rivalPhaseSeparatedImprovement: Double? = null,
    // Set only after the actual complete local grid; zero is the measured
    // maximum of the executed nonnegative per-frequency gain array.
    val maximumConditionalWhiteGain: Double? = null,
    val evaluatedFiniteInformationTemplates: Long? = null,
    val nonrepresentableInformationTemplates: Long? = null)

internal data class HunterShadowSignedDepth(val inRows: Int, val outRows: Int,
                                           val depth: Double, val weightedContrast: Double)

// Review-only: this helper can never return a production alert/candidate type.
internal object HunterCoherentShadow {
    private const val BINS = 512
    private const val MAX_PERIODS = 40_000
    private const val MAX_ROW_VISITS = 500_000_000L

    private data class Rows(val t: DoubleArray, val y: DoubleArray, val w: DoubleArray) {
        val n get() = t.size
    }

    private fun prepare(rows: List<RawFitsCadence>, checkCancelled: () -> Unit): Rows? {
        if (rows.size < 30 || rows.size > 200_000) return null
        val t = DoubleArray(rows.size)
        val y = DoubleArray(rows.size)
        val w = DoubleArray(rows.size)
        // Each sector has a free fitted mean; subtract a fixed numerical
        // origin before accumulation without assuming a zero/one flux scale.
        val originFlux = rows.first().detrendedFlux
        for ((i, row) in rows.withIndex()) {
            if (i % 1024 == 0) checkCancelled()
            val sigma = row.fluxError ?: return null
            val weight = (1/sigma)/sigma
            if (!row.btjd.isFinite() || !row.detrendedFlux.isFinite() || !sigma.isFinite() ||
                sigma<=0 || !weight.isFinite() || weight<=0 || (i>0 && row.btjd<=t[i-1])) return null
            t[i]=row.btjd
            y[i]=row.detrendedFlux-originFlux
            if (!y[i].isFinite() || !(weight*y[i]).isFinite()) return null
            w[i]=weight
        }
        return Rows(t,y,w)
    }

    /** Frozen single-sector discovery recipe. Both halves are parts of A, not
     * independent evidence. The caller must persist the nomination before B review. */
    fun searchSingleDiscovery(discovery: List<RawFitsCadence>, seedDays: Double,
                              minimumDays: Double, maximumDays: Double, durationDays: Double,
                              checkCancelled: () -> Unit = {}): HunterShadowSearch {
        checkCancelled()
        if (discovery.size < 60) return HunterShadowSearch("INVALID_DISCOVERY")
        val first = discovery.first().btjd
        val last = discovery.last().btjd
        val midpoint = (first + last) / 2
        if (!midpoint.isFinite() || first >= last) return HunterShadowSearch("INVALID_DISCOVERY")
        val split = discovery.indexOfFirst { it.btjd >= midpoint }
        if (split <= 0) return HunterShadowSearch("INVALID_DISCOVERY")
        // subList preserves all admitted rows without copying the photometry.
        // search/prepare explicitly rejects non-monotonic or invalid rows.
        return search(discovery.subList(0, split), discovery.subList(split, discovery.size),
            seedDays, minimumDays, maximumDays, doubleArrayOf(durationDays), checkCancelled)
    }

    // One common fitted depth; project out a separate constant from each discovery sector.
    // The full declared local frequency grid is scanned, or else the function abstains.
    fun search(discoveryFirst: List<RawFitsCadence>, discoverySecond: List<RawFitsCadence>,
               seedDays: Double, minimumDays: Double, maximumDays: Double,
               durationsDays: DoubleArray, checkCancelled: () -> Unit = {}): HunterShadowSearch {
        checkCancelled()
        if (!seedDays.isFinite() || !minimumDays.isFinite() || !maximumDays.isFinite() ||
            minimumDays<=0 || maximumDays<=minimumDays || seedDays !in minimumDays..maximumDays ||
            durationsDays.size !in 1..8 || durationsDays.any{!it.isFinite() || it<=0})
            return HunterShadowSearch("INVALID_SEARCH")
        val a=prepare(discoveryFirst, checkCancelled) ?: return HunterShadowSearch("INVALID_FIRST_DISCOVERY")
        val b=prepare(discoverySecond, checkCancelled) ?: return HunterShadowSearch("INVALID_SECOND_DISCOVERY")
        // This rejects overlap/reversed time ordering, not correlated noise.
        if (b.t.first()<=a.t.last()) return HunterShadowSearch("NONINDEPENDENT_DISCOVERY")
        val base=a.t.first()
        val span=b.t.last()-base
        val localMin=max(minimumDays,seedDays*.997)
        val localMax=min(maximumDays,seedDays*1.003)
        // The duty-cycle guard applies to the actual local frequency search.
        // Using the unrelated global lower search bound excluded valid longer
        // seed transits (for example 3 h at P=7 d when minimumDays=0.6 d).
        if (durationsDays.any { it >= .2*localMin }) return HunterShadowSearch("INVALID_SEARCH")
        val firstF=1/localMax
        val lastF=1/localMin
        if (!span.isFinite() || !lastF.isFinite() || span*lastF >= Math.scalb(1.0,52)/BINS)
            return HunterShadowSearch("INVALID_GRID")
        val minD=durationsDays.minOrNull()!!
        val maxStep=minD/(5*localMax*span)
        val count=ceil((lastF-firstF)/maxStep)+1
        if (!count.isFinite() || count>MAX_PERIODS || count*(a.n+b.n)>MAX_ROW_VISITS)
            return HunterShadowSearch("UNSEARCHED_BUDGET")
        val n=count.toInt()
        if (n<2 || minD/localMax*BINS<2) return HunterShadowSearch("INVALID_GRID")
        val slope=(lastF-firstF)/(n-1)
        val weights=Array(2){DoubleArray(2*BINS+1)}
        val fluxes=Array(2){DoubleArray(2*BINS+1)}
        val binWeights=Array(2){DoubleArray(BINS)}
        val binFluxes=Array(2){DoubleArray(BINS)}
        val scoreByF=DoubleArray(n)
        val durationBins=IntArray(durationsDays.size)
        val samples=arrayOf(a,b)
        var best:HunterShadowBox?=null
        var estimableTemplates=0L
        var nonrepresentableTemplates=0L
        for (i in 0 until n) {
            checkCancelled()
            val f=firstF+i*slope
            for (s in 0..1) {
                val rows=samples[s]
                val bw=binWeights[s]; val bf=binFluxes[s]
                val w=weights[s]; val y=fluxes[s]
                bw.fill(0.0); bf.fill(0.0)
                for (j in 0 until rows.n) {
                    if (j % 1024 == 0) checkCancelled()
                    val cycle=(rows.t[j]-base)*f
                    val k=((cycle-floor(cycle))*BINS).toInt().coerceIn(0,BINS-1)
                    bw[k]+=rows.w[j]
                    bf[k]+=rows.w[j]*rows.y[j]
                }
                for (j in 0 until 2*BINS) {
                    val k=j and (BINS-1)
                    w[j+1]=w[j]+bw[k]
                    y[j+1]=y[j]+bf[k]
                    if (!w[j+1].isFinite() || !y[j+1].isFinite())
                        return HunterShadowSearch("NUMERICAL_FAILURE")
                }
            }
            for (k in durationBins.indices) durationBins[k]=(durationsDays[k]*f*BINS).roundToInt()
            for (l in durationBins) for (j in 0 until BINS) {
                var info=0.0; var rhs=0.0; var valid=true
                val q=j+l
                for (s in 0..1) {
                    val w=weights[s]; val y=fluxes[s]
                    val ws=w[BINS]; val ys=y[BINS]
                    val iW=w[q]-w[j]
                    if (iW<=0 || iW>=ws) { valid=false; break }
                    info+=iW*((ws-iW)/ws)
                    rhs+=(iW/ws)*ys-(y[q]-y[j])
                }
                if (!valid) continue
                if (!info.isFinite() || !rhs.isFinite()) return HunterShadowSearch("NUMERICAL_FAILURE")
                if (info>0) {
                    val rawContrast=rhs/sqrt(info)
                    val rawGain=rawContrast*rawContrast
                    if(rawGain.isFinite()) estimableTemplates++ else nonrepresentableTemplates++
                }
                if (info<=0 || rhs<=0) continue
                val contrast=rhs/sqrt(info)
                val gain=contrast*contrast
                if (!gain.isFinite() || !(rhs/info).isFinite()) return HunterShadowSearch("NUMERICAL_FAILURE")
                if (gain>scoreByF[i]) scoreByF[i]=gain
                if (best==null || gain>best.improvement) {
                    val p=1/f
                    best=HunterShadowBox(p,base+(j+.5*l)/BINS*p,l.toDouble()/BINS*p,rhs/info,gain)
                }
            }
        }
        val maximumGain=scoreByF.maxOrNull()?.takeIf { estimableTemplates>0 && nonrepresentableTemplates==0L }
        val fit=best ?: return HunterShadowSearch("NO_POSITIVE_BOX",n,
            maximumConditionalWhiteGain=maximumGain,evaluatedFiniteInformationTemplates=estimableTemplates,
            nonrepresentableInformationTemplates=nonrepresentableTemplates)
        val aliasGap=2*fit.durationDays/fit.periodDays
        val rival=scoreByF.indices.asSequence()
            .filter { abs(firstF+it*slope-1/fit.periodDays)*span>aliasGap }
            .maxOfOrNull { scoreByF[it] }
        return HunterShadowSearch("SHADOW_LOCAL_ONLY",n,fit,rival,maximumGain,estimableTemplates,nonrepresentableTemplates)
    }

    // Freeze candidate shape and timing; this records signed evidence, never standard deviations/FAP.
    fun signedDepth(rows: List<RawFitsCadence>, box: HunterShadowBox, phaseOffset: Double,
                    checkCancelled: () -> Unit = {}): HunterShadowSignedDepth? {
        checkCancelled()
        if (!phaseOffset.isFinite() || !box.periodDays.isFinite() || !box.midTransitBtjd.isFinite() ||
            !box.durationDays.isFinite() || box.periodDays<=0 || box.durationDays<=0 ||
            box.durationDays>=.2*box.periodDays) return null
        val data=prepare(rows, checkCancelled) ?: return null
        var iw=0.0; var ow=0.0; var iy=0.0; var oy=0.0; var ni=0; var no=0
        val half=box.durationDays/(2*box.periodDays)
        for (j in 0 until data.n) {
            if (j % 256 == 0) checkCancelled()
            val c=(data.t[j]-box.midTransitBtjd)/box.periodDays-Math.IEEEremainder(phaseOffset,1.0)
            if (!c.isFinite() || Math.ulp(c)>=half) return null
            if (abs(c-round(c))<half) {
                iw+=data.w[j]; iy+=data.w[j]*data.y[j]; ni++
            } else {
                ow+=data.w[j]; oy+=data.w[j]*data.y[j]; no++
            }
        }
        if (iw<=0 || ow<=0 || !(iw+ow).isFinite()) return null
        val depth=oy/ow-iy/iw
        val score=depth*sqrt(min(iw,ow)*(max(iw,ow)/(iw+ow)))
        return if(depth.isFinite() && score.isFinite()) HunterShadowSignedDepth(ni,no,depth,score) else null
    }
}
