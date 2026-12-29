package com.synthesis.engine.xilon
import java.io.File

/** Resolved production numerical slice only, no Android execution or automatic candidate promotion. */
fun main(args:Array<String>) {
    val root = File(args.single())
    val engine = Engine()
    println("source\ttic\tsector\tvalidA\tvalidB\tgrid\tminPeriod\tmaxPeriod\tdetectionStatus\tdepthStatus\tA_epochs\tSDE\tpublicPeriod\ttrialPeriod\tBTJD\tdurationHours\tdepthPpm")
    val rows = File(root,"tested-products.tsv").readLines().filter{it.isNotBlank()}.map { it.split('\t') }
    for (pair in rows.chunked(2)) {
        fun read(r:List<String>): List<RawFitsCadence> {
            val t = requireNotNull(engine.parseTessFitsLightCurve(File(root,r[4])))
            check(t.headerTicId?.trim()?.toLongOrNull() == r[2].toLong() && t.sector==r[3].toInt())
            check(t.fluxColumnName=="PDCSAP_FLUX" && t.qualityFlagStatus=="FILTERED_QUALITY_ZERO")
            return engine.detrendLightCurve(t.times,t.fluxes,t.fluxErrors,preserveNativeSampling=true)
        }
        val a=read(pair[0]); val b=read(pair[1])
        check(a.last().btjd < b.first().btjd)
        val window=requireNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
        val fit=engine.runBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints)
        val trial=fit.diagnosticBox
        check(!fit.isSignificant || trial?.periodDays==fit.bestPeriodDays)
        val label=pair[0]
        println(listOf(label[0],label[2],label[3]+"/"+pair[1][3],a.size,b.size,window.gridPoints,window.minimum,window.maximum,
            fit.detectionStatus,trial?.depthPpm?.let(HunterResiduals::depthGate),fit.distinctTransitEpochsCount,fit.uncensoredSde,
            fit.bestPeriodDays.takeIf{it>0},trial?.periodDays,trial?.epochBtjd,trial?.durationHours,trial?.depthPpm).joinToString("\t"))
    }
}
