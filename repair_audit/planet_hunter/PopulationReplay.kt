package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

/** Astronomy benchmark only; no alerts, retries, or production thresholds change. */
fun main(args: Array<String>) {
    val engine = Engine()
    val destination = File(args[0])
    println("stratum\tplanet\ttic\tsectorA\tsectorB\tstatus\tperiod\tdepthPpm\tidentityWithin1Pct\tBsupport\toffSupport\tBpasses\tvetoABpasses\tminPeriod\tmaxPeriod\treferenceInBand\tgridPoints\tSDE\tphaseControlHits")
    for (line in File(args[1]).readLines().drop(1).filter { it.isNotBlank() }) {
        val fields = line.split('\t')
        val (category, label, tic, expectedPeriod, sectorA) = fields
        val sectorB = fields[5]
        try {
            val (a, b) = listOf(fields[6] to sectorA, fields[8] to sectorB).map { (name, sector) ->
                val fits = checkNotNull(engine.parseTessFitsLightCurve(File(destination,name).readBytes()))
                check(fits.headerTicId?.trim()?.toLongOrNull() == tic.toLong() && fits.sector == sector.toInt())
                check(fits.fluxColumnName == "PDCSAP_FLUX" && fits.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
                check(matchesTessCadence(fits.nativeCadenceSeconds,120))
                engine.detrendLightCurve(fits.times, fits.fluxes, fits.fluxErrors)
            }
            check(a.last().btjd < b.first().btjd)
            val spanA = a.last().btjd - a.first().btjd
            val spanB = b.last().btjd - b.first().btjd
            val low = if (category == "USP") .20 else .60
            val high = minOf(if (category == "USP") .60 else 30.0,minOf(spanA,spanB)/2)
            check(high > low)
            val grid = ceil(ln(high / low) / ln1p((if (category == "USP") .005 else .05) / spanA)).toInt() + 1
            val fit = engine.runBoxLeastSquares(a,low,high,grid)
            val period = fit.bestPeriodDays
            // Root candidate status is never overridden. No B flux is used for discovery.
            if (period <= 0.0) {
                println(listOf(category,label,tic,sectorA,sectorB,fit.detectionStatus,"NA","NA","NA","NA","NA","NA","NA",low,high,expectedPeriod.toDouble() in low..high,grid,fit.sde,"NA").joinToString("\t"))
                continue
            }
            val depth = fit.transitDepthPpm / 1e6
            val predicted = predictSector(b,fit.bestEpochBtjd,period,fit.transitDurationHours,depth)
            val control = predictSector(b,fit.bestEpochBtjd + period/8,period,fit.transitDurationHours,depth)
            val vetoA = engine.computeOddEvenAndSecondary(a,period,fit.bestEpochBtjd,fit.transitDurationHours)
            val vetoB = engine.computeOddEvenAndSecondary(b,period,fit.bestEpochBtjd,fit.transitDurationHours)
            val morphology = listOf(vetoA,vetoB).all { PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr) }
            val identity = abs(period / expectedPeriod.toDouble() - 1) <= .01
            println(listOf(category,label,tic,sectorA,sectorB,fit.detectionStatus,period,fit.transitDepthPpm,
                identity,"${predicted.supported}/${predicted.covered}","${control.supported}/${control.covered}",
                HunterResiduals.passesRepeat(1,predicted),morphology,low,high,expectedPeriod.toDouble() in low..high,grid,fit.sde,predicted.control).joinToString("\t"))
            if (identity && HunterResiduals.passesRepeat(1,predicted) && morphology) {
                // A fixed periodic data-loss challenge on real samples, not an
                // observed mask or an independent validation of residual searching.
                fun thin(rows: List<RawFitsCadence>): List<RawFitsCadence> =
                    rows.filter { ((it.btjd - rows.first().btjd) % 1.0) < .60 }
                val ta = thin(a)
                val tb = thin(b)
                check(ta.size >= 200 && tb.size >= 200)
                val ga = HunterResiduals.residualGate(ta,a,a.size)
                val gb = HunterResiduals.residualGate(tb,b,b.size)
                val retainedFit = engine.runBoxLeastSquares(ta,low,high,grid)
                val retainedB = if (retainedFit.bestPeriodDays > 0) predictSector(tb,retainedFit.bestEpochBtjd,
                    retainedFit.bestPeriodDays,retainedFit.transitDurationHours,retainedFit.transitDepthPpm / 1e6) else null
                System.err.println("THINNED_REAL_CADENCES TIC=$tic retainedA=${ta.size}/${a.size} " +
                    "retainedB=${tb.size}/${b.size} gateA=$ga gateB=$gb refit=${retainedFit.bestPeriodDays} " +
                    "heldOut=${retainedB?.supported}/${retainedB?.covered} status=${retainedB?.status}")
            }
        } catch (e: Exception) {
            println(listOf(category,label,tic,sectorA,sectorB,"BLOCKED_${e.javaClass.simpleName}",
                "NA","NA","NA","NA","NA","NA","NA","NA","NA","NA","NA","NA","NA").joinToString("\t"))
        }
    }
}
