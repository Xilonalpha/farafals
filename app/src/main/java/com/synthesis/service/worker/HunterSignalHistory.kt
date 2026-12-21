package com.synthesis.service.worker

import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterTceMatcher
import org.json.JSONArray
import org.json.JSONObject

/** Multiple signal receipts may share a TIC. An old TIC-only flag is never a veto. */
internal object HunterSignalHistory {
    private const val MAX_PER_HOST = 12

    fun read(history: String?, legacy: String?): List<JSONObject> {
        val array = history?.let { runCatching { JSONArray(it) }.getOrNull() }
        return if (array != null) {
            (0 until minOf(array.length(), MAX_PER_HOST)).mapNotNull(array::optJSONObject)
        } else listOfNotNull(legacy?.let { runCatching { JSONObject(it) }.getOrNull() })
    }

    private fun ephemeris(row: JSONObject) = runCatching {
        HunterEphemeris(row.getLong("tic"), row.getDouble("period"), row.getDouble("epoch"), row.getDouble("duration"))
    }.getOrNull()

    fun alreadyReviewed(candidate: JSONObject, history: List<JSONObject>): Boolean {
        val local = ephemeris(candidate) ?: return false
        val start = candidate.optDouble("startBtjd", local.epochBtjd)
        val end = candidate.optDouble("endBtjd", local.epochBtjd)
        if (!start.isFinite() || !end.isFinite() || start > end) return false
        return history.any { prior ->
            // Compare only like outcomes: changed catalogue evidence updates the review.
            candidate.has("catalogDisposition") && prior.has("catalogDisposition") &&
                prior.optString("catalogDisposition") == candidate.optString("catalogDisposition") &&
                ephemeris(prior)?.let { HunterTceMatcher.compare(local, it, start, end)?.multiplier == 1 } == true
        }
    }

    fun prepend(candidate: JSONObject, history: List<JSONObject>): String =
        JSONArray((listOf(candidate) + history).take(MAX_PER_HOST)).toString()
}
