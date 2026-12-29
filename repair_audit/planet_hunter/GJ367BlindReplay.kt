package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

/** Known ultra-short positive control; not a new alert or threshold. */
fun main(args: Array<String>) {
    check(args.size == 2)
    val engine = Engine()
    val parsed = args.zip(listOf(35,36)).map { (file, sector) ->
        val p = checkNotNull(engine.parseTessFitsLightCurve(File(file).readBytes()))
        check(p.headerTicId?.trim()?.toLongOrNull() == 34068865L && p.sector == sector)
        check(p.fluxColumnName == "PDCSAP_FLUX" && p.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        check(matchesTessCadence(p.nativeCadenceSeconds,120))
        p
    }
    for (native in listOf(false,true)) {
        val (a,b) = parsed.map { p ->
            engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,preserveNativeSampling=native)
        }
        check(a.last().btjd < b.first().btjd)
        val span = a.last().btjd-a.first().btjd
        val grid = ceil(ln(.35 / .20) / ln1p(.005 / span)).toInt()+1
        val fit = engine.runBoxLeastSquares(a,.20,.35,grid)
        val period = fit.bestPeriodDays
        val identity = fit.isSignificant && abs(period - .32192260000) < .00015
        val held = predictSector(b,fit.bestEpochBtjd,period,fit.transitDurationHours,fit.transitDepthPpm/1e6)
        val off = predictSector(b,fit.bestEpochBtjd+period/8,period,fit.transitDurationHours,fit.transitDepthPpm/1e6)
        val morphology = if (fit.isSignificant) listOf(a,b).all { set ->
            val veto = engine.computeOddEvenAndSecondary(set,period,fit.bestEpochBtjd,fit.transitDurationHours)
            PlanetHunterPolicy.passesVeto(veto.oddEvenSigmaDiff,veto.secondarySnr)
        } else false
        check(!HunterResiduals.passesRepeat(1,held)) { "changed holdout requires independent science review" }
        if (native) {
            check(identity && fit.distinctTransitEpochsCount < HunterResiduals.requiredEvents(1))
            check(held.status == "CONTROL_ALERT" && off.supported > 0)
        } else check(!identity)
        println("GJ367_BLIND_DIAGNOSTIC TIC=34068865 S35>S36 native=$native grid=$grid " +
            "period=$period depth=${fit.transitDepthPpm} SDE=${fit.sde} A_support=${fit.distinctTransitEpochsCount} identity=$identity " +
            "B=${held.supported}/${held.covered} ${held.status} phaseControlHits=${held.control} " +
            "off=${off.supported}/${off.covered} ${off.status} vetoAB=$morphology samplesA=${a.size} samplesB=${b.size}")
    }
}
