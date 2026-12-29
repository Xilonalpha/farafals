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
                 durationHours:Double,check:()->Unit={}):Evidence? {
        if(a.isEmpty()||b.isEmpty()||a.last().btjd>=b.first().btjd)return null
        val width=durationHours/24/period
        val ar=points(a,epoch,period,width,check)?:return null
        val br=points(b,epoch,period,width,check)?:return null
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
            val x=fa.measure(center,width)?:return
            if(x.depth>0&&(best==null||x.rankingContrast>best!!.rankingContrast))best=x
        }
        for(i in edges.indices){
            if((i and 255)==0)check()
            if(i==0||i==edges.lastIndex)consider(edges[i])
            if(i>0&&edges[i]>edges[i-1])consider(edges[i-1]+(edges[i]-edges[i-1])/2)
        }
        val discovered=best?:return null
        return Evidence(discovered,fb.measure(discovered.phase,width))
    }
}
