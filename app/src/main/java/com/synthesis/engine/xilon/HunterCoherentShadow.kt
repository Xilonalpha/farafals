package com.synthesis.engine.xilon

import kotlin.math.*
import java.security.MessageDigest
import java.nio.ByteBuffer

internal data class HunterShadowBox(val periodDays: Double, val midTransitBtjd: Double, val durationDays: Double,
                                    val commonDepth: Double, val improvement: Double)
internal data class HunterShadowSearch(val state: String, val trialPeriods: Int = 0,
    val best: HunterShadowBox? = null, val rivalPhaseSeparatedImprovement: Double? = null,
    // Set only after the actual complete local grid; zero is the measured
    // maximum of the executed nonnegative per-frequency gain array.
    val maximumConditionalWhiteGain: Double? = null,
    val evaluatedFiniteInformationTemplates: Long? = null,
    val nonrepresentableInformationTemplates: Long? = null)

internal data class HunterCoherentGridEvidence(
    val originBtjd: Double, val firstFrequency: Double, val frequencyStep: Double,
    val durationsDays: DoubleArray, val maximumPositiveGain: DoubleArray,
    val finiteInformationCounts: LongArray, val nonrepresentableInformationCounts: LongArray,
    val templateEvidence: HunterCoherentTemplateEvidence? = null
)

internal data class HunterCoherentTemplateEvidence(val visited:Long,val structurallyUnavailable:Long,
    val finite:Long,val nonrepresentable:Long,val positive:Long,val orderedSha256:String,
    val minSigned:Double?,val maxSigned:Double?)

internal data class HunterShadowSignedDepth(val inRows: Int, val outRows: Int,
                                           val depth: Double, val weightedContrast: Double)


// A-only conditional stability diagnostic. It is not a calibrated uncertainty interval.
internal data class HunterTimingStabilityPoint(
    val periodDays: Double, val epochBtjd: Double, val anchorBtjd: Double,
    val anchorCycle: Double, val gridHalfPeriodDays: Double, val phaseHalfDays: Double,
    val trialPeriods: Int
) {
    fun isValid(): Boolean = periodDays.isFinite() && periodDays>0 &&
        epochBtjd.isFinite() && anchorBtjd.isFinite() &&
        anchorCycle.isFinite() && abs(anchorCycle)<Math.scalb(1.0,52) &&
        anchorCycle==round(anchorCycle) && gridHalfPeriodDays.isFinite() &&
        gridHalfPeriodDays>=0 && phaseHalfDays.isFinite() && phaseHalfDays>=0 &&
        trialPeriods>=2
}
internal data class HunterTimingProjection(
    val cycle: Double, val minOffsetMinutes: Double, val maxOffsetMinutes: Double,
    val conditionalScaleMinutes: Double
)
internal class HunterTimingStability private constructor(
    val state: String, val full: HunterTimingStabilityPoint?,
    val deletions: List<HunterTimingStabilityPoint>, val deletionStates: List<String>,
    val variancePeriod: Double?=null, val varianceAnchor: Double?=null,
    val covariancePeriodAnchor: Double?=null
) {
    companion object {
        fun unavailable(state: String, full: HunterTimingStabilityPoint?=null,
                        deletions: List<HunterTimingStabilityPoint> = emptyList(),
                        states: List<String> = emptyList()) =
            HunterTimingStability(state,full,deletions.toList(),states.toList())

        // Covariance is constructed as a Gram matrix, not independently supplied.
        // Four complete finite refits on A are required; the samples may be dependent.
        fun fromDeletions(full: HunterTimingStabilityPoint,
                          reps: List<HunterTimingStabilityPoint>,
                          states: List<String>): HunterTimingStability {
            if(!full.isValid() || reps.size!=4 || states.size!=4 ||
                states.any{it!="SHADOW_LOCAL_ONLY"} || reps.any{!it.isValid()})
                return unavailable("PARTIAL_DELETE_STABILITY",full,reps,states)
            val mp=reps.map{it.periodDays}.average()
            val mt=reps.map{it.anchorBtjd}.average()
            val vp=.75*reps.sumOf{(it.periodDays-mp).pow(2)}
            val vt=.75*reps.sumOf{(it.anchorBtjd-mt).pow(2)}
            val cov=.75*reps.sumOf{(it.periodDays-mp)*(it.anchorBtjd-mt)}
            if(!vp.isFinite() || !vt.isFinite() || !cov.isFinite())
                return unavailable("NONREPRESENTABLE_COVARIANCE",full,reps,states)
            // Cauchy-Schwarz, tested without overflowing vp*vt. Roundoff tolerance
            // is numerical only, not a significance threshold.
            val scale=sqrt(vp)*sqrt(vt)
            if(!scale.isFinite() || abs(cov)>scale+8*Math.ulp(max(scale,abs(cov))))
                return unavailable("NONREPRESENTABLE_COVARIANCE",full,reps,states)
            return HunterTimingStability("A_BLOCK_STABILITY_DESCRIPTIVE_NOT_CI",
                full,reps.toList(),states.toList(),vp,vt,cov)
        }
    }

    // Only a B timestamp enters here. No B flux, noise estimate or fitted phase.
    fun project(geometryBtjd: Double): HunterTimingProjection? {
        val x=full ?: return null
        if(state!="A_BLOCK_STABILITY_DESCRIPTIVE_NOT_CI" || deletions.size!=4 ||
            variancePeriod==null || varianceAnchor==null || covariancePeriodAnchor==null ||
            !geometryBtjd.isFinite()) return null
        val k=round((geometryBtjd-x.anchorBtjd)/x.periodDays)
        if(!k.isFinite() || abs(k)>=Math.scalb(1.0,52)) return null
        val ref=x.anchorBtjd+k*x.periodDays
        if(!ref.isFinite()) return null
        val bounds=(listOf(x)+deletions).map {
            val center=it.anchorBtjd+k*it.periodDays-ref
            val pad=(abs(it.anchorCycle+k)+1)*it.gridHalfPeriodDays+it.phaseHalfDays
            (center-pad) to (center+pad)
        }
        // Equivalent to V(T0)+k²V(P)+2kCov(T0,P), avoids cancellation
        // in near perfectly anticorrelated centered replicates.
        val mp=deletions.map{it.periodDays}.average()
        val mt=deletions.map{it.anchorBtjd}.average()
        val variance=.75*deletions.sumOf {
            val delta=(it.anchorBtjd-mt)+k*(it.periodDays-mp)
            delta*delta
        }
        if(!variance.isFinite() ||
            bounds.any{!it.first.isFinite() || !it.second.isFinite()}) return null
        val low=bounds.minOf{it.first}*1440
        val high=bounds.maxOf{it.second}*1440
        val scale=sqrt(variance)*1440
        if(!low.isFinite() || !high.isFinite() || !scale.isFinite()) return null
        return HunterTimingProjection(k,low,high,scale)
    }
}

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
                              checkCancelled: () -> Unit = {}): HunterShadowSearch =
        searchSingleDiscovery(discovery,seedDays,minimumDays,maximumDays,durationDays,null,checkCancelled)

    fun searchSingleDiscovery(discovery: List<RawFitsCadence>, seedDays: Double,
                              minimumDays: Double, maximumDays: Double, durationDays: Double,
                              captureGrid: ((HunterCoherentGridEvidence)->Unit)?,
                              checkCancelled: () -> Unit): HunterShadowSearch {
        return searchSingleDiscoveryCaptured(discovery,seedDays,minimumDays,maximumDays,durationDays,captureGrid,null,checkCancelled)
    }

    /** Optional raw sink for exact research readback; existing grid capture remains unchanged. */
    fun searchSingleDiscoveryCaptured(discovery:List<RawFitsCadence>,seedDays:Double,
        minimumDays:Double,maximumDays:Double,durationDays:Double,
        captureGrid:((HunterCoherentGridEvidence)->Unit)?,templateSink:((ByteArray)->Unit)?,
        checkCancelled:()->Unit):HunterShadowSearch {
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
        return searchInternal(discovery.subList(0, split), discovery.subList(split, discovery.size),
            seedDays, minimumDays, maximumDays, doubleArrayOf(durationDays), captureGrid, checkCancelled,templateSink)
    }

    // One common fitted depth; project out a separate constant from each discovery sector.
    // The full declared local frequency grid is scanned, or else the function abstains.
    fun search(discoveryFirst: List<RawFitsCadence>, discoverySecond: List<RawFitsCadence>,
               seedDays: Double, minimumDays: Double, maximumDays: Double,
               durationsDays: DoubleArray, checkCancelled: () -> Unit = {}): HunterShadowSearch =
        searchInternal(discoveryFirst,discoverySecond,seedDays,minimumDays,maximumDays,durationsDays,null,checkCancelled)

    private fun searchInternal(discoveryFirst: List<RawFitsCadence>, discoverySecond: List<RawFitsCadence>,
               seedDays: Double, minimumDays: Double, maximumDays: Double,
               durationsDays: DoubleArray, captureGrid: ((HunterCoherentGridEvidence)->Unit)?,
               checkCancelled: () -> Unit, templateSink:((ByteArray)->Unit)?=null): HunterShadowSearch {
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
        val finiteByF=if(captureGrid!=null) LongArray(n) else null
        val nonrepresentableByF=if(captureGrid!=null) LongArray(n) else null
        val durationBins=IntArray(durationsDays.size)
        val samples=arrayOf(a,b)
        var best:HunterShadowBox?=null
        var estimableTemplates=0L
        var nonrepresentableTemplates=0L
        val templateHash=if(captureGrid!=null||templateSink!=null)MessageDigest.getInstance("SHA-256") else null
        val buffer=if(templateHash!=null)ByteBuffer.allocate(37) else null
        var visited=0L;var unavailable=0L;var positive=0L
        var minSigned:Double?=null;var maxSigned:Double?=null
        fun retain(i:Int,l:Int,j:Int,status:Int,info:Double,rhs:Double,signed:Double) {
            val md=templateHash?:return;val b=checkNotNull(buffer)
            visited++;if(status==0)unavailable++
            if(status==1) {
                if(signed>0)positive++
                if(minSigned==null||signed<minSigned!!)minSigned=signed
                if(maxSigned==null||signed>maxSigned!!)maxSigned=signed
            }
            b.clear();b.putInt(i).putInt(l).putInt(j).put(status.toByte())
                .putLong(info.toRawBits()).putLong(rhs.toRawBits()).putLong(signed.toRawBits())
            md.update(b.array());templateSink?.invoke(b.array().copyOf())
        }
        for (i in 0 until n) {
            checkCancelled()
            val finiteBefore=estimableTemplates
            val nonrepresentableBefore=nonrepresentableTemplates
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
                if (!valid) { retain(i,l,j,0,0.0,0.0,0.0);continue }
                if (!info.isFinite() || !rhs.isFinite()) return HunterShadowSearch("NUMERICAL_FAILURE")
                if (info>0) {
                    val rawContrast=rhs/sqrt(info)
                    val rawGain=rawContrast*rawContrast
                    if(rawGain.isFinite()) { estimableTemplates++;retain(i,l,j,1,info,rhs,rawContrast) }
                    else { nonrepresentableTemplates++;retain(i,l,j,2,info,rhs,rawContrast) }
                } else retain(i,l,j,0,info,rhs,0.0)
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
            finiteByF?.set(i,estimableTemplates-finiteBefore)
            nonrepresentableByF?.set(i,nonrepresentableTemplates-nonrepresentableBefore)
        }
        // The research hook receives original completed local-grid score words;
        // zero in an empty frequency bin is not a measured zero statistic.
        captureGrid?.invoke(HunterCoherentGridEvidence(base,firstF,slope,durationsDays.copyOf(),
            scoreByF,checkNotNull(finiteByF),checkNotNull(nonrepresentableByF),
            templateHash?.let { md ->
                check(visited==unavailable+estimableTemplates+nonrepresentableTemplates)
                HunterCoherentTemplateEvidence(visited,unavailable,estimableTemplates,nonrepresentableTemplates,positive,
                    md.digest().joinToString(""){"%02x".format(it)},minSigned,maxSigned)
            }))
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


    /** Experimental standalone-only diagnostic: never invoked by a discovery worker.
     * Four temporal-quarter A deletions, same original seed, midpoint and duration.
     * Existing per-search budget and caller cancellation apply to every refit. */
    fun timingStability(discovery: List<RawFitsCadence>, seedDays: Double,
                        minimumDays: Double, maximumDays: Double, durationDays: Double,
                        fullSearch: HunterShadowSearch,
                        checkCancelled: () -> Unit = {}): HunterTimingStability {
        checkCancelled()
        if(fullSearch.state!="SHADOW_LOCAL_ONLY" || fullSearch.best==null)
            return HunterTimingStability.unavailable("NO_FULL_A_FIT")
        if(discovery.size<60 || !seedDays.isFinite() || !minimumDays.isFinite() ||
            !maximumDays.isFinite() || !durationDays.isFinite() || durationDays<=0 ||
            minimumDays<=0 || maximumDays<=minimumDays || seedDays !in minimumDays..maximumDays)
            return HunterTimingStability.unavailable("INVALID_DISCOVERY")
        val first=discovery.first().btjd; val last=discovery.last().btjd
        val mid=(first+last)/2; val span=last-first
        if(!mid.isFinite() || !span.isFinite() || span<=0)
            return HunterTimingStability.unavailable("INVALID_DISCOVERY")
        for(i in discovery.indices) {
            if(i%1024==0) checkCancelled()
            if(!discovery[i].btjd.isFinite() || (i>0 && discovery[i].btjd<=discovery[i-1].btjd))
                return HunterTimingStability.unavailable("INVALID_DISCOVERY")
        }
        val f0=1/min(maximumDays,seedDays*1.003)
        val f1=1/max(minimumDays,seedDays*.997)
        fun point(s: HunterShadowSearch, anchor: Double): HunterTimingStabilityPoint? {
            val p=s.best ?: return null
            if(s.state!="SHADOW_LOCAL_ONLY" || s.trialPeriods<2 ||
                !p.periodDays.isFinite() || p.periodDays<=0) return null
            val half=(f1-f0)/(s.trialPeriods-1)/2
            val f=1/p.periodDays
            if(!half.isFinite() || half<=0 || f<=half) return null
            val grid=max(abs(1/(f-half)-p.periodDays),abs(1/(f+half)-p.periodDays))
            val cycle=round((anchor-p.midTransitBtjd)/p.periodDays)
            return HunterTimingStabilityPoint(p.periodDays,p.midTransitBtjd,
                p.midTransitBtjd+cycle*p.periodDays,cycle,grid,p.periodDays/(2*BINS),s.trialPeriods)
                .takeIf{it.isValid()}
        }
        val full=point(fullSearch,mid)
            ?: return HunterTimingStability.unavailable("NO_ESTIMABLE_FULL_GRID")
        val reps=mutableListOf<HunterTimingStabilityPoint>()
        val states=mutableListOf<String>()
        for(k in 0..3) {
            checkCancelled()
            val retained=discovery.filterIndexed { i,x ->
                if(i%1024==0) checkCancelled()
                min(3,floor(4*(x.btjd-first)/span).toInt())!=k
            }
            if(retained.size==discovery.size) { states+="EMPTY_BLOCK"; continue }
            val s=search(retained.filter{it.btjd<mid},retained.filter{it.btjd>=mid},
                seedDays,minimumDays,maximumDays,doubleArrayOf(durationDays),checkCancelled)
            states+=s.state
            point(s,full.anchorBtjd)?.let{reps+=it}
        }
        return HunterTimingStability.fromDeletions(full,reps,states)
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
