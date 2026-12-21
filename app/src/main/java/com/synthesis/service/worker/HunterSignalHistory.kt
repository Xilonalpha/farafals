package com.synthesis.service.worker

import com.synthesis.engine.xilon.HunterTceMatcher
import org.json.JSONArray
import org.json.JSONObject

/** Multiple signal receipts may share a TIC. An old TIC-only flag is never a veto. */
internal object HunterSignalHistory {
    private const val MAX_PER_HOST = 12

    private val receiptFields = listOf("review", "shaA", "shaB", "discoveryProducts", "validationProducts")

    private fun timingOnly(row: com.google.gson.JsonObject) = receiptFields.none(row::has)

    private fun usable(row: com.google.gson.JsonObject, expectedTic: Long?): Boolean {
        val e = HunterEvidenceIdentity.ephemeris(row) ?: return false
        if (expectedTic != null && e.tic != expectedTic) return false
        if (HunterEvidenceIdentity.window(row,e) == null) return false
        if (!timingOnly(row))
            return HunterEvidenceIdentity.review(row)
        // Historical analytical/cache-only rows may match ephemerides, but cannot export as reviews.
        return true
    }

    fun latestReview(raw: String?): JSONObject? = HunterEvidenceIdentity.obj(raw)
        ?.takeIf(HunterEvidenceIdentity::review)?.let { JSONObject(it.toString()) }

    fun sameReceipt(a: JSONObject, b: JSONObject): Boolean {
        val x = HunterEvidenceIdentity.obj(a.toString()) ?: return false
        val y = HunterEvidenceIdentity.obj(b.toString()) ?: return false
        return HunterEvidenceIdentity.canonicalHash(x) == HunterEvidenceIdentity.canonicalHash(y)
    }

    fun read(history: String?, legacy: String?, archive: Map<String, *> = emptyMap<String, Any>(),
             expectedTic: Long? = null): List<JSONObject> {
        val known = hashSetOf<String>()
        val hot = HunterEvidenceIdentity.array(history)
        val rows = sequence {
            if (hot != null) for (value in hot) if (value.isJsonObject) yield(value.asJsonObject)
            HunterEvidenceIdentity.obj(legacy)?.let { yield(it) }
        }.filter { usable(it, expectedTic) }.filter { known.add(HunterEvidenceIdentity.canonicalHash(it)) }
            .take(MAX_PER_HOST)
        return buildList {
            rows.forEach { add(JSONObject(it.toString())) }
            if (expectedTic != null) for ((key, raw) in archive) {
                if (!key.startsWith("signal_archive_") || raw !is String) continue
                val row = HunterEvidenceIdentity.archiveRow(key, raw) ?: continue
                if (usable(row, expectedTic) && known.add(HunterEvidenceIdentity.canonicalHash(row))) add(JSONObject(row.toString()))
            }
        }
    }

    private fun same(candidate: JSONObject, prior: JSONObject, sameSources: Boolean): Boolean {
        val a = HunterEvidenceIdentity.obj(candidate.toString()) ?: return false
        val b = HunterEvidenceIdentity.obj(prior.toString()) ?: return false
        if (!usable(a, null) || !usable(b, null)) return false
        val local = HunterEvidenceIdentity.ephemeris(a) ?: return false
        val old = HunterEvidenceIdentity.ephemeris(b) ?: return false
        val localWindow = HunterEvidenceIdentity.window(a,local) ?: return false
        val oldWindow = HunterEvidenceIdentity.window(b,old) ?: return false
        // Old analytical entries can still deduplicate each other by timing; unknown
        // lineage never asserts sameness of two observational review receipts.
        if (sameSources && !(timingOnly(a) && timingOnly(b)) &&
            !HunterEvidenceIdentity.sameProductLineage(a, b)) return false
        // Require consistency over BOTH coverage windows, not just the narrow or latest window.
        return runCatching { HunterTceMatcher.compare(local, old, minOf(localWindow.first, oldWindow.first),
            maxOf(localWindow.second, oldWindow.second))?.multiplier == 1 }.getOrDefault(false)
    }

    fun alreadyReviewed(candidate: JSONObject, history: List<JSONObject>): Boolean = history.any { prior ->
        val kind = runCatching { HunterStatus.Kind.valueOf(candidate.optString("catalogDisposition")) }.getOrNull()
        kind != null && prior.optString("catalogDisposition") == kind.name && same(candidate, prior, sameSources = true)
    }

    // Reclassify legacy data without issuing another review notification for the same signal.
    fun previouslyAlertable(candidate: JSONObject, history: List<JSONObject>): Boolean = history.any { prior ->
        val kind = runCatching { HunterStatus.Kind.valueOf(prior.optString("catalogDisposition")) }.getOrNull()
        (!prior.has("catalogDisposition") || kind?.let(HunterExoMast::needsManualReview) == true) && same(candidate, prior, sameSources = false)
    }

    fun prepend(candidate: JSONObject, history: List<JSONObject>): String =
        JSONArray(read(JSONArray(listOf(candidate) + history.take(MAX_PER_HOST)).toString(), null)).toString()
}
