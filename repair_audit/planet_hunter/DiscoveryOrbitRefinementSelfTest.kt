package com.synthesis.engine.xilon

import kotlin.math.*

fun main() {
    val p=.31; val epoch=20.0; val duration=.012; val cadence=120.0/86400
    fun rows(sign: Double)=(0..18000).map { i ->
        val t=7.5+i*cadence
        val dt=abs(t-epoch-round((t-epoch)/p)*p)
        val signal=min(1.0,max(0.0,(duration/2-dt)/(duration*.2)))
        val f=1-sign*.001*signal + .00008*sin(4.397*i)
        RawFitsCadence(t,f,f,.0001)
    }
    val fit=checkNotNull(refineDiscoveryOrbit(rows(1.0),epoch+.001,p+.0001,duration*24,120.0))
    check(abs(fit.period-p)<.00001)
    check(abs((fit.epoch-epoch)/p-round((fit.epoch-epoch)/p))<.001)
    check(fit.conditionalSigmaDays(100.0)>fit.conditionalSigmaDays(1.0))
    val k=97.0
    check(abs(fit.conditionalSigmaDays(k).pow(2)-
        (fit.epochVariance+2*k*fit.epochPeriodCovariance+k*k*fit.periodVariance))<1e-14)
    val noSignal=rows(0.0).map { it.copy(detrendedFlux=1.0) }
    check(refineDiscoveryOrbit(noSignal,epoch,p,duration*24,120.0)==null)
    check(refineDiscoveryOrbit(rows(+1.0).reversed(),epoch,p,duration*24,120.0)==null)
    println("DISCOVERY_ORBIT_SELFTEST_PASS")
}
