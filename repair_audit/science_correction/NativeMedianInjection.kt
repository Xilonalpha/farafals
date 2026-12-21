package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs
import kotlin.math.min

/* Box injections below are deliberately artificial signal overlays on a real
 * observed background; neither this nor the observed control establishes FAP. */
fun main(args: Array<String>) {
    val engine = Engine()
    val fit = checkNotNull(engine.parseTessFitsLightCurve(File(args.single()).readBytes()))
    check(fit.headerTicId?.trim()?.toLongOrNull() == 95846542L && fit.sector == 46)
    check(fit.fluxColumnName == "PDCSAP_FLUX" && fit.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
    val time = fit.times
    val span = time.last() - time.first()
    val first = time.first()
    println("case\tinjected_period_d\tinjected_epoch_btjd\tduration_h\tinjected_depth_ppm\tinjected_cadences\tdetector_status\tfitted_period_d\tfitted_epoch_btjd\tfitted_depth_ppm\tsde\tsupported_events\tperiod_phase_match")
    val probes = listOf(
        listOf(0.0, 0.0, 0.0, 0.0),
        listOf(0.43, 0.132, 0.55, 5000.0),
        listOf(3.14, 0.867, 1.8, 1500.0),
        listOf(11.6, 2.062, 4.0, 5000.0),
        listOf(0.43, 0.132, 0.55, 80.0),
        listOf(3.14, 0.867, 1.8, 80.0)
    )
    for ((k, p) in probes.withIndex()) {
        val (period, start, hours, ppm) = p
        val epoch = first + start
        var n = 0
        val f = DoubleArray(time.size) { i ->
            if (period > 0.0 && abs(Math.IEEEremainder(time[i] - epoch, period)) <= hours / 48.0) {
                n++
                fit.fluxes[i] * (1.0 - ppm / 1e6)
            } else fit.fluxes[i]
        }
        val rows = engine.detrendLightCurve(time, f, fit.fluxErrors, preserveNativeSampling = true)
        val out = engine.runBoxLeastSquares(rows, .35, min(30.0, span * .9))
        val recovered = if (period <= 0.0) null else out.isSignificant &&
            abs(out.bestPeriodDays - period) < .02 * period &&
            (0..((span - start) / period).toInt()).all {
                abs(Math.IEEEremainder(epoch + it * period - out.bestEpochBtjd, out.bestPeriodDays)) <= hours / 48
            }
        fun signal(v: Double) = v.takeIf { out.isSignificant }
        println(listOf(if (k == 0) "OBSERVED_UNMODIFIED" else "ARTIFICIAL_$k", period.takeIf { k > 0 },
            epoch.takeIf { k > 0 }, hours.takeIf { k > 0 }, ppm.takeIf { k > 0 }, n, out.detectionStatus,
            signal(out.bestPeriodDays), signal(out.bestEpochBtjd), signal(out.transitDepthPpm),
            out.uncensoredSde, out.distinctTransitEpochsCount, recovered).joinToString("\t") { it?.toString() ?: "NA" })
    }
}
