package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.*

/** Synthetic trapezoids in real photometry. Never used to label an observed candidate. */
private const val duration = .036
private const val cadence = 120.0 / 86400
private fun integral(x: Double): Double {
    val h = duration/2
    val r = .2*duration
    return when {
        x <= -h -> 0.0
        x < -h+r -> (x+h)*(x+h)/(2*r)
        x <= h-r -> x+h-r/2
        x < h -> duration-r-(h-x)*(h-x)/(2*r)
        else -> duration-r
    }
}
private fun inject(t: Double, p: Double, epoch: Double, ppm: Int): Double {
    val x = t-epoch-round((t-epoch)/p)*p
    return 1-ppm*1e-6*(integral(x+cadence/2)-integral(x-cadence/2))/cadence
}
private fun search(engine: Engine, rows: List<RawFitsCadence>, tic: Long): List<Engine.BlsDiagnosticBox> {
    val masks = mutableListOf<HunterEphemeris>()
    val trials = mutableListOf<Engine.BlsDiagnosticBox>()
    var series = rows
    // Frozen engineering grid, no injection timing, reference or B flux here.
    val points = 1025
    repeat(3) {
        val box = engine.runBoxLeastSquares(series,.900,.965,points).diagnosticBox ?: return trials
        trials += box
        masks += HunterEphemeris(tic,box.periodDays,box.epochBtjd,box.durationHours)
        val next = HunterResiduals.apply(rows,masks)
        if (!HunterResiduals.progresses(next,series,rows.size)) return trials
        series = next
    }
    return trials
}
fun main(args: Array<String>) {
    val engine = Engine()
    val roster = File(args[1]).readLines().drop(1).map { it.split('\t') }.groupBy { it[0] }
    println("tic\tppm\trank\tperiodDays\tepochBtjd\tdiscoveryMaxMinutes\tholdoutMaxMinutes\tmatchedA\tmatchedBoth\tB_status\tsupported\tcovered\tcontrols")
    for ((tic,p,phase) in listOf(Triple("100100827",.91627,.317),Triple("309658221",.94813,.683),Triple("388857263",.92437,.231))) {
        fun read(i:Int): Engine.ParsedFitsTable {
            val r = roster.getValue(tic)[i]
            check(r[5] == listOf("DISCOVERY_1","DISCOVERY_2","HOLDOUT")[i])
            val file = File(args[0],r[6])
            check(MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) } == r[7])
            return requireNotNull(engine.parseTessFitsLightCurve(file)).also {
                check(it.headerTicId?.trim()?.toLong() == tic.toLong() && it.sector == r[1].toInt())
                check(it.fluxColumnName=="PDCSAP_FLUX" && it.qualityFlagStatus=="FILTERED_QUALITY_ZERO")
                check(matchesTessCadence(it.nativeCadenceSeconds,120) && it.fluxUncertaintyStatus=="COMPLETE")
            }
        }
        val a = read(0)
        val b = read(1)
        check(a.times.last()<b.times.first())
        val epoch = a.times.first()+phase*p
        fun series(table: Engine.ParsedFitsTable, ppm:Int): List<RawFitsCadence> {
            val flux = DoubleArray(table.times.size) { i -> table.fluxes[i]*inject(table.times[i],p,epoch,ppm) }
            if (ppm==0) check(flux.contentEquals(table.fluxes))
            return engine.detrendLightCurve(table.times,flux,table.fluxErrors,preserveNativeSampling=true)
        }
        val frozen = listOf(0,75,600).associateWith { ppm -> search(engine,series(a,ppm)+series(b,ppm),tic.toLong()) }
        val h = read(2)
        check(b.times.last()<h.times.first())
        for ((ppm,boxes) in frozen) {
            val holdout = series(h,ppm)
            check(boxes.isNotEmpty())
            for ((i,box) in boxes.withIndex()) {
                fun distance(t: Double): Double {
                    val expected = epoch+round((t-epoch)/p)*p
                    val predicted = box.epochBtjd+round((expected-box.epochBtjd)/box.periodDays)*box.periodDays
                    return abs(predicted-expected)*1440
                }
                val da = listOf(a,b).maxOf { max(distance(it.times.first()),distance(it.times.last())) }
                val dh = max(distance(h.times.first()),distance(h.times.last()))
                val test = predictSector(holdout,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6)
                println(listOf(tic,ppm,i+1,box.periodDays,box.epochBtjd,da,dh,
                    if (ppm==0) "NA" else da<duration*720,
                    if (ppm==0) "NA" else max(da,dh)<duration*720,
                    test.status,test.supported,test.covered,test.control).joinToString("\t"))
            }
        }
    }
}
