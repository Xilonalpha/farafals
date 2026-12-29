package com.synthesis.engine.xilon

/** A 3:2 EB alias alternates eclipse parity. The two intervening trains
 * are missed by quarter/half controls. Freeze both offsets before reading B.
 * This only routes an ambiguous period to review, never classifies the star. */
internal fun thirdAliasConflict(a: List<RawFitsCadence>, b: List<RawFitsCadence>,
    epoch: Double, period: Double, hours: Double, depth: Double, pass: Int,
    check: () -> Unit = {}): Boolean {
    if (a.isEmpty() || b.isEmpty() || a.last().btjd >= b.first().btjd ||
        !period.isFinite() || period <= 0 || !hours.isFinite() || hours <= 0 ||
        hours >= 4 * period || !epoch.isFinite() || !depth.isFinite() || depth <= 0 || depth >= 1) return false
    val offsets = doubleArrayOf(epoch + period / 3, epoch + 2 * period / 3)
    for (rows in listOf(a,b)) for (t in offsets) {
        check()
        if (!HunterResiduals.passesRepeat(pass, predictSector(rows,t,period,hours,depth))) return false
    }
    return true
}
