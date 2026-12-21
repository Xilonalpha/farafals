package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

/** Standalone diagnostic of the exact production math, not a candidate gate. */
fun main(args: Array<String>) {
    check(args.size == 2)
    val engine = Engine()
    val data = args.zip(listOf(77, 78)).map { (file, sector) ->
        val p = checkNotNull(engine.parseTessFitsLightCurve(File(file).readBytes()))
        check(p.headerTicId?.trim()?.toLongOrNull() == 372207328L && p.sector == sector)
        check(p.fluxColumnName == "PDCSAP_FLUX" && p.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        check(matchesTessCadence(p.nativeCadenceSeconds, 120))
        engine.detrendLightCurve(p.times, p.fluxes, p.fluxErrors)
    }
    val (a, b) = data
    check(a.last().btjd < b.first().btjd)
    val span = a.last().btjd - a.first().btjd
    val grid = ceil(ln(.35 / .2) / ln1p(.005 / span)).toInt() + 1
    val fit = engine.runBoxLeastSquares(a, .2, .35, grid)
    val prediction = predictSector(b, fit.bestEpochBtjd, fit.bestPeriodDays,
        fit.transitDurationHours, fit.transitDepthPpm / 1e6)
    // A further fixed off-event phase on the same real holdout, predeclared
    // independently of the B flux. Correlated with the other controls, not a FAP.
    val offEvent = predictSector(b, fit.bestEpochBtjd + fit.bestPeriodDays / 8,
        fit.bestPeriodDays, fit.transitDurationHours, fit.transitDepthPpm / 1e6)
    check(!HunterResiduals.passesRepeat(1, offEvent))
    // Published period checked only after blind search and fixed-ephemeris holdout.
    check(abs(fit.bestPeriodDays - .2792210) < .0001 && fit.isSignificant)
    check(prediction.supported > 0 && !HunterResiduals.passesRepeat(1, prediction))
    println("SUB035_DIAGNOSTIC_ONLY TIC=372207328 sectors=77,78 period=${fit.bestPeriodDays} " +
        "SDE=${fit.sde} A=${fit.distinctTransitEpochsCount} B=${prediction.supported}/${prediction.covered} " +
        "B_status=${prediction.status} controls=${prediction.control} off=${offEvent.supported}/${offEvent.covered} ${offEvent.status} grid=$grid A_rows=${a.size} B_rows=${b.size}")
}
