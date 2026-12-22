package com.synthesis.service.worker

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
            if (recover(rank, row.getDouble("trialPeriodDays"))?.toString() != row.toString())
                throw IOException("Alternative checkpoint write verification failed")
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
