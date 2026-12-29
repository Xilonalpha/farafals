package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

/** Fixed catalogue ephemerides: known-planet diagnostic only, never blind validation. */
fun main(args: Array<String>) {
    val engine = Engine()
    val data = File(args[0])
    println("label\tTIC\tsector\tnativeS\tmode\tclean\tretained\tmedianSpacingS\tcovered\tsupported\tstatus\tphaseControlHits\toffCovered\toffSupported\tepochPlusPeriodErrorTermScaleMinutes")
    for (line in File(args[1]).readLines().drop(1).filter { it.isNotBlank() }) {
        val x = line.split('\t')
        val label = x[0]; val tic = x[1].toLong(); val sector = x[2].toInt(); val cadence = x[3].toInt()
        val p = x[4].toDouble(); val epoch = x[5].toDouble(); val duration = x[6].toDouble()
        val ppm = x[7].toDouble(); val sigmaP = x[8].toDouble(); val sigmaEpoch = x[9].toDouble()
        val parsed = checkNotNull(engine.parseTessFitsLightCurve(File(data,x[10]).readBytes()))
        check(parsed.headerTicId?.trim()?.toLongOrNull() == tic && parsed.sector == sector)
        check(matchesTessCadence(parsed.nativeCadenceSeconds, cadence) &&
            parsed.fluxColumnName == "PDCSAP_FLUX" && parsed.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        for (native in listOf(false,true)) {
            val rows = engine.detrendLightCurve(parsed.times, parsed.fluxes, parsed.fluxErrors,
                preserveNativeSampling = native)
            val err = rows.maxOf { sigmaEpoch + abs(round((it.btjd - epoch) / p)) * sigmaP } * 1440
            val hit = predictSector(rows,epoch,p,duration,ppm/1e6)
            val control = predictSector(rows,epoch+p/8,p,duration,ppm/1e6)
            println(listOf(label,tic,sector,cadence,if (native) "native" else "grouped",parsed.times.size,rows.size,
                tessAnalyzedMedianSpacingSeconds(rows),hit.covered,hit.supported,hit.status,hit.control,
                control.covered,control.supported,err).joinToString("\t"))
        }
    }
}
