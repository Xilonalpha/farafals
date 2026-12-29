package com.synthesis.engine.xilon

import kotlin.math.*

data class PhaseControl(val percent: Int, val covered: Int, val hits: Int)

data class TransitShape(val boxR2: Double, val waveR2: Double, val harmonic: Int,
                        val controlEvents: Int, val controls: List<PhaseControl> = emptyList()) {
    val waveAlert: Boolean get() = waveR2 >= 0.35 && waveR2 > boxR2 + 0.10
    val hasControlCoverage: Boolean get() = controls.size == 3 && controls.all { it.covered > 0 }
    val needsReview: Boolean get() = waveAlert || controlEvents > 0 || !hasControlCoverage
}

internal fun phaseControls(rows: List<RawFitsCadence>, epoch: Double, period: Double,
                           hours: Double, depth: Double): List<PhaseControl> =
    phaseControls(rows,epoch,period,hours,depth,null)

internal fun phaseControls(rows: List<RawFitsCadence>, epoch: Double, period: Double,
                           hours: Double, depth: Double,
                           retain: ((Int,HunterGateWindowMeasurement) -> Unit)?): List<PhaseControl> {
    val half = hours / (48.0 * period)
    if (!half.isFinite() || half <= 0.0 || half >= 0.125 || !epoch.isFinite() ||
        !period.isFinite() || period <= 0.0 || !depth.isFinite() || depth <= 0 || depth >= 1)
        return emptyList()
    val valid = rows.filter { it.btjd.isFinite() && it.detrendedFlux.isFinite() }.distinctBy { it.btjd }
    return (1..3).map { step ->
        val center = epoch + period * (step / 4.0)
        val counts = mutableMapOf<Long, Int>()
        var outside = 0
        for (row in valid) {
            val cycle = (row.btjd - center) / period
            if (!cycle.isFinite() || abs(cycle) >= 4503599627370496.0) return emptyList()
            val k = floor(cycle + 0.5).toLong()
            val offset = cycle - k
            if (offset >= -half && offset < half) counts[k] = (counts[k] ?: 0) + 1
            else outside++
        }
        val covered = if (outside >= 5) counts.values.count { it >= 2 } else 0
        val hits = if (covered > 0) supportedEpochs(valid,center,period,hours,depth,
            retain?.let { sink -> { value -> sink(step*25,value) } }) else 0
        PhaseControl(step*25,covered,hits)
    }
}

internal fun compareTransitShape(rows: List<RawFitsCadence>, period: Double, epoch: Double,
                                 hours: Double, depth: Double): TransitShape? {
    if (rows.size < 20 || !period.isFinite() || period <= 0 || !epoch.isFinite() ||
        !hours.isFinite() || hours <= 0 || hours >= period*6 ||
        !depth.isFinite() || depth <= 0 || depth >= 1) return null
    val n = rows.size
    val mean = rows.map { it.detrendedFlux }.average()
    val phase = DoubleArray(n) { (rows[it].btjd - epoch) / period }
    val half = hours / (48 * period)
    val mask = BooleanArray(n) { abs(phase[it] - floor(phase[it]+0.5)) < half }
    if (mask.all { it } || mask.none { it }) return null
    val variance = rows.sumOf { (it.detrendedFlux-mean)*(it.detrendedFlux-mean) }
    if (!variance.isFinite() || variance <= 0 || phase.any { !it.isFinite() }) return null
    val adjusted = DoubleArray(n) { rows[it].detrendedFlux + if (mask[it]) depth else 0.0 }
    val center = adjusted.average()
    val box = 1 - adjusted.sumOf { (it-center)*(it-center) } / variance
    if (!box.isFinite()) return null
    var best = -1.0
    var harmonic = 0
    for (k in 1..2) {
        val s = DoubleArray(n) { sin(2*PI*k*phase[it]) }
        val c = DoubleArray(n) { cos(2*PI*k*phase[it]) }
        val sm = s.average()
        val cm = c.average()
        var ss = 0.0
        var cc = 0.0
        var sc = 0.0
        var sy = 0.0
        var cy = 0.0
        for (i in rows.indices) {
            val a = s[i]-sm
            val b = c[i]-cm
            val y = rows[i].detrendedFlux-mean
            ss += a*a
            cc += b*b
            sc += a*b
            sy += a*y
            cy += b*y
        }
        val det = ss*cc-sc*sc
        if (det <= 1e-12*ss*cc) continue
        val score = (cc*sy*sy+ss*cy*cy-2*sc*sy*cy)/(det*variance)
        if (score.isFinite() && score > best) {
            best = score.coerceIn(0.0,1.0)
            harmonic = k
        }
    }
    if (harmonic == 0) return null
    val controls = phaseControls(rows,epoch,period,hours,depth)
    return TransitShape(box,best,harmonic,controls.maxOfOrNull { it.hits } ?: 0,controls)
}
