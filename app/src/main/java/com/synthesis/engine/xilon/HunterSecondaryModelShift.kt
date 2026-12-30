package com.synthesis.engine.xilon

import kotlin.math.*

/** DAVE-inspired box model-shift review. At fixed A ephemeris, find the
 * strongest disjoint secondary box over all distinct measured phase-window
 * memberships in A; evaluate ONLY that phase in B. White reported-error
 * contrast is a ranking diagnostic, not FAP or a new veto. No fixed half-
 * period assumption. Do not equate this with the DAVE C++ statistic. */
internal object HunterSecondaryModelShift {
    data class Measurement(val phase: Double,val depth: Double,val conditionalError: Double,
                           val inside: Int,val outside: Int) {
        val rankingContrast get()=depth/conditionalError
    }
    data class Evidence(val discovery: Measurement,val validation: Measurement?)
    /** Optional research-only digest of every actual A center, in visit order.
     * Each 41-byte big-endian record: center raw bits, status (0 unavailable,
     * 1 finite signed contrast, 2 nonrepresentable contrast), depth/error/
     * contrast raw bits, inside/outside Int. Null uses zero placeholder words,
     * not a measured zero. The B measurement remains a single A-fixed call.
     * No additional fit, probability, or decision is introduced. */
    data class ResearchEvidence(
        val status: String, val visitedCenters: Long, val unavailableCenters: Long,
        val finiteCenters: Long, val nonrepresentableCenters: Long, val positiveDepthCenters: Long,
        val maximumFiniteSignedContrast: Double?, val minimumFiniteSignedContrast: Double?,
        val orderedAOperandsSha256: String, val selectedA: Measurement?, val fixedB: Measurement?,
        val bEvaluated: Boolean
    )
    class ResearchCapture(private val retainWord: ((ByteArray)->Unit)? = null) {
        private val digest=java.security.MessageDigest.getInstance("SHA-256")
        private val word=java.nio.ByteBuffer.allocate(41).order(java.nio.ByteOrder.BIG_ENDIAN)
        private var visited=0L
        private var unavailable=0L
        private var finite=0L
        private var nonrepresentable=0L
        private var positive=0L
        private var maximum:Double?=null
        private var minimum:Double?=null
        private var ended:ResearchEvidence?=null
        private var started=false
        internal fun begin(){ require(!started);started=true }
        internal fun visit(center:Double,x:Measurement?) {
            require(started&&ended==null)
            val ratio=x?.rankingContrast
            val status=when { x==null -> {unavailable++;0};ratio?.isFinite()==true -> {
                finite++; val v=ratio
                maximum=maximum?.let{maxOf(it,v)}?:v
                minimum=minimum?.let{minOf(it,v)}?:v
                1
            };else -> {nonrepresentable++;2} }
            if(x!=null&&x.depth>0)positive++
            visited++
            word.clear()
            word.putLong(center.toRawBits()).put(status.toByte())
                .putLong(x?.depth?.toRawBits()?:0L).putLong(x?.conditionalError?.toRawBits()?:0L)
                .putLong(ratio?.toRawBits()?:0L).putInt(x?.inside?:0).putInt(x?.outside?:0)
            require(word.position()==41)
            digest.update(word.array())
            retainWord?.invoke(word.array().copyOf())
        }
        internal fun finish(status:String,a:Measurement?=null,b:Measurement?=null,bEvaluated:Boolean=false) {
            require(started&&ended==null&&visited==unavailable+finite+nonrepresentable&&positive<=finite+nonrepresentable)
            ended=ResearchEvidence(status,visited,unavailable,finite,nonrepresentable,positive,maximum,minimum,
                digest.digest().joinToString(""){"%02x".format(it)},a,b,bEvaluated)
        }
        fun receipt():ResearchEvidence=checkNotNull(ended){"Incomplete secondary research capture"}
    }

    private data class Point(val phase: Double,val flux: Double,val weight: Double)
    private fun phase(t:Double,epoch:Double,period:Double):Double {
        val x=(t-epoch)/period
        return x-floor(x)
    }

    private fun points(rows:List<RawFitsCadence>,epoch:Double,period:Double,width:Double,check:()->Unit):List<Point>?{
        if(rows.isEmpty()||!epoch.isFinite()||!period.isFinite()||period<=0||!width.isFinite()||width<=0||width>=.25)return null
        val out=ArrayList<Point>(rows.size)
        for((i,r) in rows.withIndex()){
            if((i and 255)==0)check()
            if(!r.btjd.isFinite()||(i>0&&r.btjd<=rows[i-1].btjd))return null
            val p=phase(r.btjd,epoch,period)
            val e=r.fluxError?:return null
            val w=1/(e*e)
            if(!p.isFinite()||!r.detrendedFlux.isFinite()||!w.isFinite()||w<=0)return null
            // Exclude the A-frozen primary before measuring secondary contrast.
            if(p>=width/2&&p<1-width/2)out.add(Point(p,r.detrendedFlux,w))
        }
        return out.sortedBy { it.phase }
    }

    private class Folded(val rows: List<Point>) {
        val weights=DoubleArray(rows.size+1)
        val weightedFlux=DoubleArray(rows.size+1)
        init {
            for(i in rows.indices){
                weights[i+1]=weights[i]+rows[i].weight
                weightedFlux[i+1]=weightedFlux[i]+rows[i].weight*rows[i].flux
            }
        }
        private fun lower(x:Double):Int {
            var a=0;var b=rows.size
            while(a<b){val m=(a+b)/2;if(rows[m].phase<x)a=m+1 else b=m}
            return a
        }
        fun measure(center:Double,width:Double):Measurement? {
            // Search centers are restricted to disjoint secondary windows,
            // so their endpoints cannot wrap into the removed primary.
            if(center<width||center>1-width)return null
            val a=lower(center-width/2);val b=lower(center+width/2)
            val inside=b-a;val outside=rows.size-inside
            if(inside<2||outside<2)return null
            val wi=weights[b]-weights[a];val wo=weights.last()-wi
            if(wi<=0||wo<=0||!wi.isFinite()||!wo.isFinite())return null
            val fi=weightedFlux[b]-weightedFlux[a]
            val depth=(weightedFlux.last()-fi)/wo-fi/wi
            val err=sqrt(1/wi+1/wo)
            return if(depth.isFinite()&&err.isFinite()&&err>0) Measurement(center,depth,err,inside,outside) else null
        }
    }

    fun evaluate(a:List<RawFitsCadence>,b:List<RawFitsCadence>,epoch:Double,period:Double,
                 durationHours:Double,check:()->Unit={}):Evidence? =
        evaluateInternal(a,b,epoch,period,durationHours,null,check)

    fun evaluateCaptured(a:List<RawFitsCadence>,b:List<RawFitsCadence>,epoch:Double,period:Double,
                         durationHours:Double,capture:ResearchCapture,check:()->Unit={}):Evidence? =
        evaluateInternal(a,b,epoch,period,durationHours,capture,check)

    private fun evaluateInternal(a:List<RawFitsCadence>,b:List<RawFitsCadence>,epoch:Double,period:Double,
                 durationHours:Double,capture:ResearchCapture?,check:()->Unit):Evidence? {
        capture?.begin()
        if(a.isEmpty()||b.isEmpty()||a.last().btjd>=b.first().btjd){
            capture?.finish("UNAVAILABLE_EMPTY_OR_OVERLAPPING_INPUT");return null
        }
        val width=durationHours/24/period
        val ar=points(a,epoch,period,width,check)?:run {capture?.finish("UNAVAILABLE_A_INPUT");return null}
        val br=points(b,epoch,period,width,check)?:run {capture?.finish("UNAVAILABLE_B_INPUT");return null}
        val fa=Folded(ar);val fb=Folded(br)
        // Each measured cadence can only alter membership at these boundaries.
        // Test a representative between successive boundaries, plus endpoints.
        val edges=ArrayList<Double>(2*ar.size+2)
        edges.add(width);edges.add(1-width)
        for((i,r) in ar.withIndex()){
            if((i and 255)==0)check()
            val lo=r.phase-width/2;val hi=r.phase+width/2
            if(lo>width&&lo<1-width)edges.add(lo)
            if(hi>width&&hi<1-width)edges.add(hi)
        }
        edges.sort()
        var best:Measurement?=null
        fun consider(center:Double) {
            val measured=fa.measure(center,width)
            capture?.visit(center,measured)
            val x=measured?:return
            if(x.depth>0&&(best==null||x.rankingContrast>best!!.rankingContrast))best=x
        }
        for(i in edges.indices){
            if((i and 255)==0)check()
            if(i==0||i==edges.lastIndex)consider(edges[i])
            if(i>0&&edges[i]>edges[i-1])consider(edges[i-1]+(edges[i]-edges[i-1])/2)
        }
        val discovered=best?:run { capture?.finish("COMPLETED_NO_POSITIVE_A_NOMINATION");return null }
        val validation=fb.measure(discovered.phase,width)
        capture?.finish(if(validation==null)"COMPLETED_FIXED_B_UNAVAILABLE" else "COMPLETED_FIXED_B_MEASURED",
            discovered,validation,true)
        return Evidence(discovered,validation)
    }
}
