package com.synthesis.engine.xilon

import com.synthesis.service.worker.HunterCatalogueMembership
import com.synthesis.service.worker.HunterDiscoveryCampaign
import com.synthesis.service.worker.HunterCtoi
import java.io.File
import org.json.JSONObject

fun main(args: Array<String>) {
    val mode = args[0]
    val tic = args[1].toLong()
    if (mode == "catalog") {
        fun count(file: String, key: String, prefix: String = ""): Int {
            val rows = org.json.JSONArray(File(file).readText())
            for (i in 0 until rows.length())
                require(rows.getJSONObject(i).get(key).toString().removePrefix(prefix).trim().toLong() == tic)
            return rows.length()
        }
        val countTce = com.synthesis.service.worker.HunterExoMast.list(File(args[4]).readText()).size
        val m = HunterCatalogueMembership(count(args[2],"tid"),count(args[3],"tic_id","TIC"),countTce,
            HunterCtoi.parse(File(args[5]).readText(),tic).size)
        println(JSONObject().put("toi",m.toi).put("confirmed",m.confirmed).put("tce",m.tce).put("ctoi",m.ctoi)
            .put("selection",HunterDiscoveryCampaign.NO_RECORDED_EVENTS.eligibility(m).name))
        return
    }
    require(mode == "fit")
    val engine = Engine()
    val record = JSONObject().put("tic",tic).put("scope","NATIVE_HOST_CONTROL_NOT_ANDROID_WORKER")
    fun read(path: String, sector: Int, label: String): List<RawFitsCadence> {
        val table = checkNotNull(engine.parseTessFitsLightCurve(File(path).readBytes()))
        check(table.sector == sector && table.headerTicId?.trim()?.toLongOrNull() == tic &&
            table.fluxColumnName == "PDCSAP_FLUX" && table.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
            matchesTessCadence(table.nativeCadenceSeconds,120) && table.times.size in 1200..50_000 &&
            table.fluxErrors != null && table.fluxErrors.all { it.isFinite() && it > 0.0 })
        val native = engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors,preserveNativeSampling = true)
        record.put("raw$label",table.totalRows).put("quality$label",table.times.size).put("native$label",native.size)
        return native
    }
    val a = read(args[2],97,"A")
    val b = read(args[3],98,"B")
    check(a.last().btjd < b.first().btjd)
    val span = a.last().btjd-a.first().btjd
    val plan = checkNotNull(HunterResiduals.periodWindow(span,b.last().btjd-b.first().btjd,1))
    val costPerPoint = plan.gridWork(a.size) / plan.gridPoints
    val batch = (HunterResiduals.MAX_GRID_WORK / costPerPoint).coerceAtMost(plan.gridPoints.toLong()).toInt()
    check(batch >= 1 && plan.gridPoints <= HunterResiduals.HARD_GRID_POINTS)
    var prefix: Engine.BlsPrefix? = null
    var fitResult: Engine.BlsOutput? = null
    var completed = 0
    var slices = 0
    while (completed < plan.gridPoints) {
        val stop = (completed + batch).coerceAtMost(plan.gridPoints)
        fitResult = engine.scanBoxLeastSquares(a,plan.minimum,plan.maximum,plan.gridPoints,
            prefix=prefix, stopExclusive=stop, savePrefix={ prefix=it })
        completed = stop
        slices++
    }
    val fit = requireNotNull(fitResult)
    record.put("gridSegments",slices).put("gridWork",plan.gridWork(a.size))
    // Host uses the same ordered grid core and limit per segment. The Android
    // worker's persistent file spectrum/resume machinery is not executed here.
    val discovery = fit.isSignificant && fit.weightingMode == "WEIGHTED_FLUX_ERR" &&
        HunterResiduals.coveragePass(1,fit.distinctTransitEpochsCount) && fit.sde.isFinite() &&
        fit.sde >= HunterResiduals.minimumSde(1) && fit.bestPeriodDays in plan.minimum..plan.maximum &&
        fit.bestEpochBtjd.isFinite() && fit.transitDurationHours.isFinite() &&
        fit.transitDurationHours > 0 && fit.transitDurationHours < 6*fit.bestPeriodDays
    val depthGate = HunterResiduals.depthGate(fit.transitDepthPpm)
    val accepted = discovery && depthGate == HunterResiduals.DepthGate.WITHIN
    record.put("A_rejection", when {
        !discovery -> "DISCOVERY_GATE"
        !accepted -> "DEPTH_${depthGate.name}"
        else -> JSONObject.NULL
    }).put("A_distinctTransitEpochs",fit.distinctTransitEpochsCount)
        .put("A_sde",fit.sde.takeIf { it.isFinite() } ?: JSONObject.NULL)
    record.put("completedGrid",plan.gridPoints).put("minDays",plan.minimum).put("maxDays",plan.maximum)
        .put("engineFlag",fit.detectionStatus).put("A_gate",accepted)
        .put("period",fit.bestPeriodDays.takeIf { fit.isSignificant } ?: JSONObject.NULL)
        .put("epoch",fit.bestEpochBtjd.takeIf { fit.isSignificant } ?: JSONObject.NULL)
        .put("depthPpm",fit.transitDepthPpm.takeIf { fit.isSignificant } ?: JSONObject.NULL)
        .put("localFap","UNAVAILABLE")
    if (fit.isSignificant) {
        val fixed = HunterEphemeris(tic,fit.bestPeriodDays,fit.bestEpochBtjd,fit.transitDurationHours)
        fun sampling(rows: List<RawFitsCadence>) = HunterWindowEvidence.sampling(rows,fixed)?.let {
            JSONObject().put("centerWindows",it.sampledWindows).put("atLeastTwoCenters",it.atLeastTwoCenters)
                .put("bothHalves",it.bothHalvesSampled).put("bothHalvesAndAdjacentBaseline",it.bothHalvesAndAdjacentBaseline)
        }
        val resolution = HunterWindowEvidence.resolution(plan,span,fixed.periodDays,fixed.durationHours,HUNTER_BLS_PHASE_BINS)
        record.put("durationHours",fixed.durationHours)
            .put("A_samplingGeometry",sampling(a)).put("B_samplingGeometryOnly",sampling(b))
            .put("nearestHalfStepDriftOverDuration",resolution?.maxHalfStepDriftOverDuration)
    }
    if (accepted) {
        val held = predictSector(b,fit.bestEpochBtjd,fit.bestPeriodDays,fit.transitDurationHours,fit.transitDepthPpm/1e6)
        val av = engine.computeOddEvenAndSecondary(a,fit.bestPeriodDays,fit.bestEpochBtjd,fit.transitDurationHours)
        val bv = engine.computeOddEvenAndSecondary(b,fit.bestPeriodDays,fit.bestEpochBtjd,fit.transitDurationHours)
        record.put("B_status",held.status).put("B_supported",held.supported).put("B_covered",held.covered)
            .put("B_gate",HunterResiduals.passesRepeat(1,held))
            .put("A_veto_pass",PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr))
            .put("B_veto_pass",PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr))
    }
    println(record)
}
