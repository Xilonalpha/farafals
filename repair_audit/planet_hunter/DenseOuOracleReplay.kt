package com.synthesis.engine.xilon

/** Offline numerical replay: accepts fixed-ephemeris, synthetic controls over stdin. */
fun main() {
    val n = checkNotNull(readlnOrNull()).toInt()
    repeat(n) {
        val header = readln().split(' ').map(String::toDouble)
        val a = HunterJointTransitDiagnostic.FixedTransit(header[0],header[1],header[2])
        val b = HunterJointTransitDiagnostic.FixedTransit(header[3],header[4],header[5])
        val rows = List(header[9].toInt()) {
            val (time, flux, weight) = readln().split(' ').map(String::toDouble)
            HunterJointTransitDiagnostic.Sample(time,flux,weight)
        }
        val fit = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(rows.asSequence(),a,b,header[6],
            HunterCorrelatedTransitDiagnostic.Noise(header[7],header[8])))
        println(listOf(fit.baseline,fit.baselineSlopePerDay,fit.primaryDepth,fit.secondaryDepth,
            fit.secondaryConditionalError).joinToString(" "))
    }
}
