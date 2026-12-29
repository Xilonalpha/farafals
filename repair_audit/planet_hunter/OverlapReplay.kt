package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs

fun main(files: Array<String>) {
    check(files.size == 4)
    val engine = Engine()
    val exposure = 120.0 / 86400.0
    val hosts = listOf(Triple(335590096L,90,1.522759), Triple(46432937L,107,1.44044527))
    for ((i, host) in hosts.withIndex()) {
        val (tic, sector, publishedPeriod) = host
        val (a,b) = (0..1).map { side ->
            val t = checkNotNull(engine.parseTessFitsLightCurve(File(files[2*i+side]).readBytes()))
            check(t.headerTicId?.trim()?.toLongOrNull() == tic && t.sector == sector + side)
            check(t.fluxColumnName == "PDCSAP_FLUX" && t.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
                matchesTessCadence(t.nativeCadenceSeconds,120))
            engine.detrendLightCurve(t.times,t.fluxes,t.fluxErrors,preserveNativeSampling=true)
        }
        check(a.last().btjd < b.first().btjd)
        val window = checkNotNull(HunterResiduals.periodWindow(
            a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
        val peak = engine.runBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints)
        check(peak.isSignificant && abs(peak.bestPeriodDays - publishedPeriod) <= .003)
        val dominant = HunterJointTransitDiagnostic.FixedTransit(peak.bestPeriodDays,peak.bestEpochBtjd,
            peak.transitDurationHours / 24)
        val secondaryDuration = dominant.durationDays * .65
        val cases = listOf(
            "embedded" to HunterJointTransitDiagnostic.FixedTransit(2*dominant.period,dominant.epoch,secondaryDuration),
            "partial" to HunterJointTransitDiagnostic.FixedTransit(2*dominant.period,dominant.epoch+.42*dominant.durationDays,secondaryDuration),
            "drift" to HunterJointTransitDiagnostic.FixedTransit(.83*dominant.period,dominant.epoch+.2*dominant.durationDays,secondaryDuration),
        )
        for ((label,target) in cases) {
            fun samples(depth: Double) = b.asSequence().mapNotNull { row ->
                val sigma = row.fluxError?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
                val weight = 1.0 / (sigma*sigma)
                check(weight.isFinite())
                HunterJointTransitDiagnostic.Sample(row.btjd,
                    row.detrendedFlux - depth * target.exposureProfile(row.btjd, exposure),weight)
            }
            val base = checkNotNull(HunterJointTransitDiagnostic.fit(samples(0.0),dominant,target,exposure,false))
            val maskBase = HunterJointTransitDiagnostic.fit(samples(0.0),dominant,target,exposure,true)
            if (label == "embedded") check(maskBase == null)
            val displaced = target.copy(epoch=target.epoch+target.period/8)
            val off = checkNotNull(HunterJointTransitDiagnostic.fit(samples(95e-6),dominant,displaced,exposure,false))
            println("REAL_HOLDOUT TIC=$tic case=$label sector=${sector+1} usable=${base.rows} " +
                "overlap=${base.overlapRows} unmodified_fit_ppm=${base.secondaryDepth*1e6} " +
                "shifted_fit_ppm=${off.secondaryDepth*1e6} masked_information=${maskBase?.secondaryInformation} " +
                "joint_information=${base.secondaryInformation}")
            for (ppm in listOf(40,75,95)) {
                val fit = checkNotNull(HunterJointTransitDiagnostic.fit(samples(ppm/1e6),dominant,target,exposure,false))
                val change = (fit.secondaryDepth-base.secondaryDepth)*1e6
                check(abs(change-ppm) < 1e-6)
                println("SYNTHETIC_KNOWN_TEMPLATE TIC=$tic case=$label injected_ppm=$ppm " +
                    "raw_joint_fit_ppm=${fit.secondaryDepth*1e6} delta_ppm=$change")
            }
        }
    }
    println("CORRELATED_KNOWN_TEMPLATE_CONTROLS_NOT_BLIND_RECOVERY_OR_FAP")
}
