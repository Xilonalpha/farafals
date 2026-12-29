package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/** Numerical scope only; no changes to the production candidate gate or archive. */
fun main(args: Array<String>) {
    val engine = Engine()
    val data = File(args[0])
    val rows = File(args[1]).readLines().drop(1).map { it.split('\t') }
    val targeted = args.getOrNull(2)?.let { path ->
        File(path).readLines().drop(1).map { it.split('\t') }.map { r ->
            listOf(r[0],r[1],"FITS","TARGETED_INDEX","",r[3],r[4],r[5],r[6],r[2])
        }
    }.orEmpty()
    val products = mutableMapOf<Triple<Long,Int,Int>, List<RawFitsCadence>>()
    fun intended(s: Int) = when (s) {
        1, 2 -> 1800
        27, 28 -> 600
        67, 68 -> 200
        else -> error("Not a frozen sector")
    }
    fun emit(vararg fields: Any?) = println(fields.joinToString("\t") { it?.toString() ?: "NA" })
    for (r in rows + targeted) {
        val tic = r[0].toLong()
        val sector = r[1].toInt()
        val expected = r.getOrNull(9)?.toInt() ?: intended(sector)
        val id = Triple(tic,sector,expected)
        if (r[2] != "FITS") {
            emit("PRODUCT",tic,sector,r[2],expected)
            continue
        }
        val file = File(data,r[6])
        check(file.length() == r[7].toLong())
        val content = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(16384)
            while (true) {
                val n=stream.read(buffer)
                if (n<0) break
                content.update(buffer,0,n)
            }
        }
        check(content.digest().joinToString("") { "%02x".format(it) } == r[8])
        val t = engine.parseTessFitsLightCurve(file)
        if (t == null) {
            emit("PRODUCT",tic,sector,"KOTLIN_PARSER_REJECTED",expected)
            continue
        }
        val cadenceIsExpected = matchesTessCadence(t.nativeCadenceSeconds,expected)
        if (t.headerTicId?.trim()?.toLongOrNull() != tic || t.sector != sector || !cadenceIsExpected ||
            t.qualityFlagStatus != "FILTERED_QUALITY_ZERO" || t.fluxColumnName != "PDCSAP_FLUX" ||
            t.fluxUncertaintyStatus != "COMPLETE") {
            emit("PRODUCT",tic,sector,"INCOMPATIBLE",expected,t.nativeCadenceSeconds,t.fluxColumnName,
                t.fluxUncertaintyStatus,t.qualityFlagStatus,t.headerTicId,t.sector)
            continue
        }
        val n = engine.detrendLightCurve(t.times,t.fluxes,t.fluxErrors,preserveNativeSampling=true)
        val g = engine.detrendLightCurve(t.times,t.fluxes,t.fluxErrors,preserveNativeSampling=false)
        products[id] = n
        emit("PRODUCT",tic,sector,"VERIFIED_METADATA",expected,t.nativeCadenceSeconds,t.totalRows,
            t.times.size,n.size,tessAnalyzedMedianSpacingSeconds(n),g.size,tessAnalyzedMedianSpacingSeconds(g))
    }
    val pairs = rows.map { it[0].toLong() }.distinct().flatMap { tic ->
        listOf(Triple(tic,1 to 2,1800),Triple(tic,27 to 28,600),Triple(tic,67 to 68,200))
    } + targeted.map { Triple(it[0].toLong(),27 to 28,it[9].toInt()) }.distinct()
    for ((tic,pair,step) in pairs) {
        val (sa,sb) = pair
        val a = products[Triple(tic,sa,step)]
        val b = products[Triple(tic,sb,step)]
        val id = "$sa/$sb"
        if (a == null || b == null || a.size < 10 || b.size < 10) {
            emit("PAIR",tic,id,step,"MISSING_OR_INCOMPATIBLE_PRODUCT")
            continue
        }
        check(a.last().btjd < b.first().btjd)
        val window = HunterResiduals.periodWindow(a.last().btjd-a.first().btjd, b.last().btjd-b.first().btjd,1)
        if (window == null) {
            emit("PAIR",tic,id,step,"UNSEARCHABLE_WINDOW")
            continue
        }
        val fit = engine.runBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints)
        val box = fit.diagnosticBox
        val held = box?.let { predictSector(b,it.epochBtjd,it.periodDays,it.durationHours,it.depthPpm/1e6) }
        val supported = box?.let { abs(it.periodDays) > 0.0 && fit.isSignificant &&
            fit.sde >= HunterResiduals.minimumSde(1) &&
            HunterResiduals.coveragePass(1,fit.distinctTransitEpochsCount) &&
            HunterResiduals.depthGate(it.depthPpm) == HunterResiduals.DepthGate.WITHIN }
        emit("PAIR",tic,id,step,fit.detectionStatus,window.minimum,window.maximum,window.gridPoints,
            fit.uncensoredSde,fit.distinctTransitEpochsCount,box?.periodDays,box?.epochBtjd,box?.durationHours,
            box?.depthPpm,supported,held?.status,held?.supported,held?.covered,held?.control,
            held?.let { HunterResiduals.passesRepeat(1,it) })
    }
}
