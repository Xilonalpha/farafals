package com.synthesis.engine.xilon

import kotlin.math.*

fun main() {
    val p=.32121; val t0=.045; val w=.019; val cadence=120.0/86400
    fun rows(t:Double, baseline:Double, depth:Double)=(0..3800).map { i ->
        val time=t+i*cadence
        val cycle=(time-t0)/p
        val dip=abs(cycle-round(cycle))<w/(2*p)
        val f=baseline-(if(dip) depth else 0.0)+.00003*sin(5.718*i)
        RawFitsCadence(time,f,f,.0003)
    }
    val a=rows(0.0,1.003,.0009)
    val b=rows(88.0,.997,.0009)
    val fit=checkNotNull(HunterCoherentShadow.search(a,b,.3213,.3,.35,doubleArrayOf(w)).best)
    check(abs(1/fit.periodDays-1/p)*(b.last().btjd-a.first().btjd)*p<w/5 && abs(fit.commonDepth-.0009)<.00015)
    val control=rows(140.0,1.0,0.0)
    val held=rows(140.0,1.0,.0009)
    check(checkNotNull(HunterCoherentShadow.signedDepth(held,fit,0.0)).depth>.00065)
    check(checkNotNull(HunterCoherentShadow.signedDepth(held,fit,.5)).depth<0)
    check(abs(checkNotNull(HunterCoherentShadow.signedDepth(control,fit,0.0)).depth)<.00002)
    check(HunterCoherentShadow.search(b,a,.3213,.3,.35,doubleArrayOf(w)).state=="NONINDEPENDENT_DISCOVERY")
    check(HunterCoherentShadow.search(a,rows(100000.0,1.0,.0009),.3213,.3,.35,doubleArrayOf(w)).state=="UNSEARCHED_BUDGET")
    check(HunterCoherentShadow.search(a,b,0.0,.3,.35,doubleArrayOf(w)).state=="INVALID_SEARCH")
    println("KOTLIN_COHERENT_SHADOW_SELFTEST_PASS")
}
