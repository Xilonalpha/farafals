package com.synthesis.engine.xilon

import com.synthesis.service.worker.HunterMonoReceipt
import java.io.File
import org.json.JSONObject

fun main() {
    val engine = Engine()
    generateSequence(::readLine).forEach { line ->
        val (tic, sector, file, url, sha) = line.split('\t')
        val table = checkNotNull(engine.parseTessFitsLightCurve(File(line.substringAfterLast('\t')).readBytes()))
        check(table.headerTicId?.trim()?.toLongOrNull() == tic.toLong() && table.sector == sector.toInt())
        check(table.fluxColumnName == "PDCSAP_FLUX" && table.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        check(matchesTessCadence(table.nativeCadenceSeconds, 120))
        val points = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors, preserveNativeSampling = true)
        val result = JSONObject()
        val dip = measureIsolatedDip(points) { outcome, groups ->
            result.put("dipScreenOutcome", outcome.name).put("qualifyingThresholdGroups", groups ?: JSONObject.NULL)
        }
        // A separate diagnostic, never used to promote or export a production event.
        val medianRaw = table.fluxes.sorted()[table.fluxes.size / 2]
        val normalized = table.times.indices.map { index ->
            val y = table.fluxes[index]
            RawFitsCadence(table.times[index], y, y / medianRaw - 1.0,
                table.fluxErrors?.get(index)?.div(medianRaw))
        }
        val rawControl = JSONObject().put("scope", "GLOBAL_PDCSAP_NORMALIZATION_DIAGNOSTIC_NOT_PRODUCTION")
        val diagnosticDip = measureIsolatedDip(normalized) { outcome, groups ->
            rawControl.put("outcome", outcome.name).put("groups", groups ?: JSONObject.NULL)
        }
        rawControl.put("diagnosticDepthPpm", diagnosticDip?.relativeDepthPpm ?: JSONObject.NULL)
        rawControl.put("diagnosticEpochBtjd", diagnosticDip?.epochBtjd ?: JSONObject.NULL)
        result.put("rawControl", rawControl)
        println(result.put("tic", tic.toLong()).put("sector", sector.toInt()).put("filename", file)
            .put("url", url).put("sha256", sha).put("rawRows", table.totalRows)
            .put("qualityRows", table.times.size).put("nativeDetrendedRows", points.size)
            .put("dip", dip?.let { HunterMonoReceipt.event(sector.toInt(), file, url, sha, it) } ?: JSONObject.NULL))
    }
}
