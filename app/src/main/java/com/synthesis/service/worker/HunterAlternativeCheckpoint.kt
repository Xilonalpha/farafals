package com.synthesis.service.worker

import com.synthesis.engine.xilon.AstropyBls
import com.synthesis.engine.xilon.RawFitsCadence
import com.synthesis.engine.xilon.predictSector
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONObject

/**
 * Coverage of the explicitly selected A-ranked alternatives, not all other peaks.
 * A completed BLS grid is not a completed alternative review. Each rank is committed
 * before yielding; B remains evaluation-only and these receipts never promote a signal.
 */
internal class HunterAlternativeCheckpoint(
    root: File,
    gridIdentity: String,
    pass: Int,
    reason: String,
    periods: List<Double>,
) {
    private val periods = periods.toList()
    private val identity: String
    private val directory: File

    init {
        require(gridIdentity.isNotBlank() && pass > 0 && reason.matches(Regex("[A-Z_]+")))
        require(this.periods.all { it.isFinite() && it > 0.0 } && this.periods.distinct().size == this.periods.size)
        val input = buildString {
            append("HUNTER_SHADOW_REVIEW_V2\n")
            append(gridIdentity.length).append(':').append(gridIdentity).append('\n')
            append(pass).append('\n').append(reason).append('\n')
            this@HunterAlternativeCheckpoint.periods.forEach { append(it.toRawBits()).append('\n') }
        }
        identity = HunterResumableTransport.sha(input.toByteArray(Charsets.UTF_8))
        directory = File(root, "alternatives-$identity")
    }

    class SliceExpired : Exception()

    data class Progress(val outcomes: List<JSONObject>, val required: Int) {
        val complete get() = outcomes.size == required
    }

    @Throws(IOException::class)
    fun resume(checkActive: () -> Unit, sliceExpired: () -> Boolean,
               evaluate: (Double) -> JSONObject?): Progress {
        val evaluated = arrayListOf<JSONObject>()
        for ((rank, period) in periods.withIndex()) {
            checkActive()
            val old = recover(rank, period)
            if (old != null) {
                evaluated += old
                continue
            }
            if (sliceExpired()) break
            val result = try { evaluate(period) } catch (_: SliceExpired) { break }
            checkActive()
            val row = JSONObject().put("rank", rank + 1).put("trialPeriodDays", period)
                .put("outcome", if (result == null) "NO_ESTIMABLE_BOX" else "BOX_TESTED")
            if (result != null) row.put("box", result)
            commit(rank, row)
            evaluated += row
        }
        return Progress(evaluated, periods.size)
    }

    private fun recover(rank: Int, period: Double): JSONObject? {
        val file = File(directory, "$rank.json")
        if (!file.isFile || file.length() !in 66L..4096L) return null
        val stored = file.readText(Charsets.UTF_8)
        val newline = stored.indexOf('\n')
        if (newline != 64) return null
        val payload = stored.substring(newline + 1)
        if (stored.substring(0, newline) != HunterResumableTransport.sha(payload.toByteArray(Charsets.UTF_8))) return null
        return try {
            val wrapper = JSONObject(payload)
            val row = wrapper.getJSONObject("row")
            if (wrapper.getString("identity") != identity || row.getInt("rank") != rank + 1 ||
                row.getDouble("trialPeriodDays").toRawBits() != period.toRawBits()) return null
            when (row.getString("outcome")) {
                "NO_ESTIMABLE_BOX" -> row.takeUnless { it.has("box") }
                "BOX_TESTED" -> row.takeIf { it.optJSONObject("box") != null }
                else -> null
            }
        } catch (_: org.json.JSONException) { null }
    }

    private fun commit(rank: Int, row: JSONObject) {
        val path = directory.toPath()
        Files.createDirectories(path)
        val dest = path.resolve("$rank.json")
        val payload = JSONObject().put("identity", identity).put("row", row).toString().toByteArray(Charsets.UTF_8)
        val envelope = (HunterResumableTransport.sha(payload) + "\n").toByteArray(Charsets.UTF_8) + payload
        if (envelope.size > 4096) throw IOException("Alternative receipt representation")
        val temp = Files.createTempFile(path, "rank$rank-", ".part")
        try {
            FileOutputStream(temp.toFile()).use { it.write(envelope); it.fd.sync() }
            Files.move(temp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            // Verify the exact committed bytes, then validate the decoded rank.
            // JSON object property order is not semantic and can change on parse
            // (host org.json reorders sufficiently large objects).
            if (!Files.readAllBytes(dest).contentEquals(envelope) ||
                recover(rank, row.getDouble("trialPeriodDays")) == null)
                throw IOException("Alternative checkpoint write verification failed")
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}

/** The full A-nominated shortlist remains review evidence. B results are recorded,
 * not used to select the compatibility maximum or to create a detection decision. */
internal fun summarizeNativeTrialEvidence(
    result: JSONObject, progress: HunterAlternativeCheckpoint.Progress
): JSONObject {
    require(progress.complete)
    val fits = progress.outcomes.mapNotNull { it.optJSONObject("box") }
    result.put("evaluated",fits.size).put("completedTrials",progress.outcomes.size)
        .put("trialOutcomes",org.json.JSONArray(progress.outcomes))
    val best = fits.maxByOrNull { it.getDouble("logLikelihood") }
        ?: return result.put("status","UNAVAILABLE")
    result.put("status",if (fits.size == progress.required) "COMPLETE" else "PARTIAL")
    // Explicit fields avoid overwriting the outer provenance, scope or gate.
    for (field in listOf("periodDays","epochBtjd","durationHours","relativeDepth",
        "conditionalDepthError","logLikelihood","conditionalSnr","fixedBStatus",
        "coveredB","supportedB","controlB","B_controlCoverage","A_morphologyPass","B_morphologyPass")) {
        if (best.has(field)) result.put(field,best.get(field))
    }
    return result
}

/** Shared Kotlin/NDK review route used by the autonomous worker and reproducible
 * host replay. The discovery-only prepared input determines the ephemeris;
 * the independent series is evaluated at that fixed ephemeris. */
internal fun evaluateNativeTrial(
    prepared: AstropyBls.Prepared, period: Double,
    discovery: List<RawFitsCadence>, holdout: List<RawFitsCadence>,
    check: () -> Unit,
    morphologyPass: (List<RawFitsCadence>, Double, Double, Double) -> Boolean
): JSONObject? {
    val fit = prepared.fit(period,check) ?: return null
    val hours = fit.durationDays*24
    val validation = predictSector(holdout,fit.epoch,fit.period,hours,fit.depth)
    check()
    val av = morphologyPass(discovery,fit.period,fit.epoch,hours)
    check()
    val bv = morphologyPass(holdout,fit.period,fit.epoch,hours)
    check()
    return JSONObject().put("periodDays",fit.period).put("epochBtjd",fit.epoch)
        .put("durationHours",hours).put("relativeDepth",fit.depth)
        .put("conditionalDepthError",fit.error).put("logLikelihood",fit.likelihood)
        .put("conditionalSnr",fit.snr)
        .put("fixedBStatus",validation.status).put("coveredB",validation.covered)
        .put("supportedB",validation.supported).put("controlB",validation.control)
        .put("B_controlCoverage",validation.hasControlCoverage)
        .put("A_morphologyPass",av).put("B_morphologyPass",bv)
}
