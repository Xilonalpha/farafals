package com.synthesis.engine.xilon

/** A 3:2 EB alias alternates eclipse parity. The two intervening trains
 * are missed by quarter/half controls. Freeze both offsets before reading B.
 * This only routes an ambiguous period to review, never classifies the star. */
internal fun thirdAliasConflict(a: List<RawFitsCadence>, b: List<RawFitsCadence>,
    epoch: Double, period: Double, hours: Double, depth: Double, pass: Int,
    check: () -> Unit = {}): Boolean =
    thirdAliasConflict(a,b,epoch,period,hours,depth,pass,null,check)

internal fun thirdAliasConflict(a: List<RawFitsCadence>, b: List<RawFitsCadence>,
    epoch: Double, period: Double, hours: Double, depth: Double, pass: Int,
    observer:HunterGateVisitObserver?, check: () -> Unit = {}): Boolean {
    if (a.isEmpty() || b.isEmpty() || a.last().btjd >= b.first().btjd ||
        !period.isFinite() || period <= 0 || !hours.isFinite() || hours <= 0 ||
        hours >= 4 * period || !epoch.isFinite() || !depth.isFinite() || depth <= 0 || depth >= 1) return false
    val offsets = doubleArrayOf(epoch + period / 3, epoch + 2 * period / 3)
    for ((group,rows) in listOf(a,b).withIndex()) for ((index,t) in offsets.withIndex()) {
        check()
        val route=(if(group==0)"A_THIRD_ALIAS_" else "B_THIRD_ALIAS_")+(index+1)
        val result=predictSector(rows,t,period,hours,depth,
            observer?.let { o -> { phase,value -> o.retain(route,phase,value) } })
        observer?.complete(route,rows,t,result)
        if (!HunterResiduals.passesRepeat(pass, result)) return false
    }
    return true
}
