package com.synthesis.engine.xilon
import kotlin.math.*
fun main() {
    val a=OrbitRefinement(0.0,.300001,1e-8,3e-12,1e-12,.001,21.0)
    val b=OrbitRefinement(120.0,.299999,1e-8,1e-12,1e-10,.001,21.0)
    val fit=checkNotNull(combineDiscoveryOrbits(a,b,.2,.4).selected)
    check(fit.cycleGap==400L && abs(fit.fit.period-.3)<1.1e-5)
    check(fit.fit.periodVariance<=a.periodVariance)
    check(combineDiscoveryOrbits(a,b.copy(period=.6),.2,.7).state=="INCOMPATIBLE_PERIOD_BASINS")
    check(combineDiscoveryOrbits(a,b.copy(epoch=-1.0),.2,.7).state=="INVALID_DISCOVERY")
    val wide=a.copy(period=.3,periodVariance=1e-7)
    check(combineDiscoveryOrbits(wide,b.copy(epoch=12000.0,period=.3,periodVariance=1e-7),.2,.4)
        .state=="MULTIPLE_LOCAL_ALIASES")
    check(combineDiscoveryOrbits(wide,b.copy(epoch=1e10,period=.3,periodVariance=1e-7),.2,.4)
        .state=="ALIAS_BUDGET_UNRESOLVED")
    println("MULTISECTOR_EPHEMERIS_SELFTEST_PASS")
}
