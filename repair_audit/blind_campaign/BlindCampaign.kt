package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

// Native-cadence pair correlations, excluding primary-event windows and
// ignoring gaps instead of treating adjacent surviving rows as consecutive.
private fun residualAcf(rows: List<RawFitsCadence>, period: Double, epoch: Double, durationHours: Double, lag: Int): String {
    val filtered = rows.filter { x ->
        if (!period.isFinite() || period <= 0.0 || !epoch.isFinite() || durationHours <= 0.0) {
            true
        } else {
            val cycle = (x.btjd - epoch) / period
            abs(cycle - kotlin.math.round(cycle)) * period > durationHours / 24.0
        }
    }
    val timeLag = lag / 720.0
    val tolerance = 0.15 / 720.0
    var j = 0
    var n = 0
    var xs = 0.0
    var ys = 0.0
    var xx = 0.0
    var yy = 0.0
    var xy = 0.0
    for (i in filtered.indices) {
        val x = filtered[i]
        val aim = x.btjd + timeLag
        while (j < filtered.size && filtered[j].btjd < aim - tolerance) j++
        if (j == filtered.size || abs(filtered[j].btjd - aim) > tolerance) continue
        val y = filtered[j]
        val a = x.detrendedFlux - 1.0
        val b = y.detrendedFlux - 1.0
        n++
        xs += a
        ys += b
        xx += a * a
        yy += b * b
        xy += a * b
    }
    if (n < 2) return "NA:$n"
    val norm = sqrt((xx - xs * xs / n) * (yy - ys * ys / n))
    return if (norm > 0) "${(xy - xs * ys / n) / norm}:$n" else "NA:$n"
}

fun main(args: Array<String>) {
    val engine = Engine()
    println("tic\tsector\trole\traw_rows\tquality_rows\tanalyzed_cadences\tbaseline_d\tstatus\tperiod_d\tepoch_btjd\tdepth_ppm\tduration_h\tsde\ttransit_epochs\tresidual_trials\tresidual_peaks\tacf_2min_n\tacf_10min_n\tacf_60min_n")
    for (line in File(args[0]).readLines()) {
        val (tic, sector, role, file) = line.split('\t')
        val fits = checkNotNull(engine.parseTessFitsLightCurve(File(file).readBytes()))
        check(fits.headerTicId?.trim()?.toLongOrNull() == tic.toLong() && fits.sector == sector.toInt())
        check(fits.fluxColumnName == "PDCSAP_FLUX" && fits.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        check(matchesTessCadence(fits.nativeCadenceSeconds,120))
        val rows = engine.detrendLightCurve(fits.times, fits.fluxes, fits.fluxErrors, preserveNativeSampling = true)
        val span = rows.last().btjd - rows.first().btjd
        val fit = engine.runBoxLeastSquares(rows,0.5,min(30.0,span*0.9))
        val trials = mutableListOf<String>()
        val peaks = engine.searchMaskedPeaksAudited(rows,fit,0.5,30.0,{ trials += it.detectionStatus },{})
        println(listOf(tic,sector,role,fits.totalRows,fits.times.size,rows.size,span,fit.detectionStatus,
            fit.bestPeriodDays.takeIf { fit.isSignificant }, fit.bestEpochBtjd.takeIf { fit.isSignificant },
            fit.transitDepthPpm.takeIf { fit.isSignificant },fit.transitDurationHours.takeIf { fit.isSignificant },
            fit.uncensoredSde,fit.distinctTransitEpochsCount,trials.joinToString(","),
            peaks.joinToString(";") { listOf(it.periodDays,it.epochBtjd,it.sde,it.samples,it.epochs).joinToString(",") },
            *listOf(1,5,30).map { lag -> residualAcf(rows,fit.bestPeriodDays,fit.bestEpochBtjd,fit.transitDurationHours,lag) }.toTypedArray())
            .joinToString("\t") { it?.toString() ?: "NA" })
    }
}
