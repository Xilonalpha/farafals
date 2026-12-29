package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest

/** Held-out test of the review coverage, not an automatic promotion or a null-sample calibration. */
fun main(args: Array<String>) {
    val data = File(args[0])
    val engine = Engine()
    val roster = File(args[1]).readLines().drop(1).map { it.split('\t') }.groupBy { it[0] }
    fun emit(vararg fields: Any?) = println(fields.joinToString("\t") { it?.toString() ?: "NA" })
    emit("scopeType","tic","sectorsAB","arm","rankOrAvailability","periodDays","epochBTJD",
        "durationHours","depthPpm","sde","A_transits","holdoutStatus","B_supported","B_covered","B_control","B_repeatGate")
    for ((tic, plan) in roster) {
        check(plan.size == 2 && plan[0][2] == "A" && plan[1][2] == "B")
        val sectors = plan.joinToString("/") { it[1] }
        if (plan.any { it[9] != "FITS" }) {
            emit("TARGET",tic,sectors,"NONE","INPUT_UNAVAILABLE")
            continue
        }
        fun parse(r: List<String>): List<RawFitsCadence> {
            val f = File(data,r[7])
            check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) } == r[8])
            val table = requireNotNull(engine.parseTessFitsLightCurve(f))
            check(table.headerTicId?.trim()?.toLongOrNull() == tic.toLong() && table.sector == r[1].toInt())
            check(matchesTessCadence(table.nativeCadenceSeconds,120) && table.fluxColumnName == "PDCSAP_FLUX" &&
                table.qualityFlagStatus == "FILTERED_QUALITY_ZERO" && table.fluxUncertaintyStatus == "COMPLETE")
            return engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors,preserveNativeSampling=true)
        }
        val a = parse(plan[0])
        val b = parse(plan[1])
        check(a.last().btjd < b.first().btjd)
        val aSpan = a.last().btjd-a.first().btjd
        val bSpan = b.last().btjd-b.first().btjd
        val window = requireNotNull(HunterResiduals.periodWindow(aSpan,bSpan,1))
        val scan = requireNotNull(engine.scanBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints,
            collectShadowRegions=true,adaptiveRegions=args.getOrNull(2)=="ADAPTIVE"))
        fun row(arm: String, rank: Int, box: Engine.BlsDiagnosticBox?) {
            // Fixed prediction: no changes based on B flux.
            val hb = box?.let { predictSector(b,it.epochBtjd,it.periodDays,it.durationHours,it.depthPpm/1e6) }
            emit("TRIAL",tic,sectors,arm,rank,box?.periodDays,box?.epochBtjd,box?.durationHours,
                box?.depthPpm,scan.uncensoredSde.takeIf { arm=="DOMINANT" },
                scan.distinctTransitEpochsCount.takeIf { arm=="DOMINANT" },hb?.status,hb?.supported,
                hb?.covered,hb?.control,hb?.let { HunterResiduals.passesRepeat(1,it) })
        }
        row("DOMINANT",0,scan.diagnosticBox)
        if (args.getOrNull(2) in listOf("SHORT","ULTRA")) {
            val ultra = args[2] == "ULTRA"
            val bands = listOfNotNull(HunterResiduals.periodWindow(aSpan,bSpan,1,shortBand=true),
                if (ultra) HunterResiduals.ultraWindow(aSpan,bSpan,1) else null)
            check(bands.size == if (ultra) 2 else 1)
            for ((index,short) in bands.withIndex()) {
                val fit = requireNotNull(engine.scanBoxLeastSquares(a,short.minimum,short.maximum,short.gridPoints))
                val box = fit.diagnosticBox
                val held = box?.let { predictSector(b,it.epochBtjd,it.periodDays,it.durationHours,it.depthPpm/1e6) }
                emit("TRIAL",tic,sectors,if (index==0) "SHORT_BAND_REVIEW" else "ULTRA_REVIEW_ONLY",0,box?.periodDays,box?.epochBtjd,box?.durationHours,
                    box?.depthPpm,fit.uncensoredSde,fit.distinctTransitEpochsCount,held?.status,held?.supported,
                    held?.covered,held?.control,held?.let { HunterResiduals.passesRepeat(1,it) })
            }
            continue
        }
        val before = if (args.getOrNull(2) == "ADAPTIVE") {
            val previous = requireNotNull(engine.scanBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints,
                collectShadowRegions=true))
            check(previous == scan.copy(shadowRegionTrials=previous.shadowRegionTrials))
            check(scan.shadowRegionTrials.take(previous.shadowRegionTrials.size) == previous.shadowRegionTrials)
            previous.shadowRegionTrials
        } else engine.shadowTrialPeriods(scan.periodogram,aSpan)
        val after = scan.shadowRegionTrials
        emit("COVERAGE",tic,sectors,"BEFORE_ROSTER_SIZE",before.size)
        emit("COVERAGE",tic,sectors,"AFTER_ROSTER_SIZE",after.size)
        for ((arm, periods) in listOf("BEFORE" to before,"AFTER" to after)) {
            for ((i,p) in periods.withIndex()) row(arm,i+1,engine.refitFixedBoxForReview(a,p) {})
        }
    }
}
