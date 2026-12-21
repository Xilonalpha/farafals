package com.synthesis.service.worker

import java.io.Writer
import java.io.StringWriter
import com.google.gson.GsonBuilder
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** No inferred FAP or uncertainty is ever added to local Hunter receipts. */
internal object PlanetHunterEvidenceExport {
    private val gson=GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create()

    data class Snapshot(
        val savedReview: String?, val lastSourceReceipt: String?, val pair: String,
        val status: String, val processed: Long, val savedCount: Long, val exportedAt: Long,
        val signalHistory: String? = null,
        val allStoredSignals: Map<String, *> = emptyMap<String, Any>(),
    )
    private val scalars=listOf("tic","sectorA","sectorB","fileA","fileB","shaA","shaB","nA","nB","period",
        "epoch","duration","searchPass","minSearchedPeriodDays","maxSearchedPeriodDays","gridPoints","gridPointLimit","gridDriftDaysPerStep","minRequiredEpochs","gridWorkSpent","gridWorkLimit","retainedA","retainedB","depth","sde","B_supported","B_covered","B_control_support","A_oddEven","B_oddEven",
        "A_secondary","B_secondary","catalogs","catalogDisposition","signalAssessment","campaign","tceListUrl","toiHostEntries","confirmedHostEntries","ebSha","reviewedAt","review")
    private val provenance=listOf("pair","archivesSha","previousCursor","indexIntersection","ebExcluded","lastTic","decision","legacyCursor","legacySameInputs","replayOldCohortSize","replayOldCohortDone")

    private fun obj(s: String?): JsonObject? = s?.let {
        runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull()
    }

    private fun validatedReview(s: String?): JsonObject? = obj(s)?.takeIf {
        it.get("review")?.asString=="LOCAL_REPEATED_SIGNAL_ONLY_NOT_A_CONFIRMED_PLANET" &&
            it.get("tic")?.asLong?.let { tic -> tic > 0 } == true &&
            listOf("shaA","shaB").all { k -> it.get(k)?.asString?.matches(Regex("[0-9a-f]{64}")) == true }
    }
    private fun numberOrText(o: JsonObject?,name: String): String =
        o?.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    private fun csv(s: String) = "\"" + s.replace("\"","\"\"") + "\""

    fun filename(s: Snapshot, extension: String): String {
        require(extension == "csv" || extension == "json")
        val id=runCatching { validatedReview(s.savedReview)?.get("tic")?.asLong }.getOrNull()
        return if (id!=null) "SINTESYS-Hunter-TIC-$id.$extension" else "SINTESYS-Hunter-provenienta.$extension"
    }

    private fun review(s: Snapshot): JsonObject? = runCatching { validatedReview(s.savedReview) }.getOrNull()

    private val savedRowKey = Regex("review_[0-9]+")
    private val savedHistoryKey = Regex("signal_reviews_[0-9]+")

    private fun receipts(s: Snapshot): Sequence<JsonObject> = sequence {
        val keySeen = hashSetOf<String>()
        val source = sequence {
            // Validate and emit intact receipts; latest and hot histories can mirror archive rows.
            for ((k,v) in s.allStoredSignals.toSortedMap()) if (v is String) when {
                k.startsWith("signal_archive_") || savedRowKey.matches(k) -> yield(v)
                savedHistoryKey.matches(k) -> {
                    val array = runCatching { JsonParser.parseString(v).asJsonArray }.getOrNull()
                    if (array != null) for (value in array) yield(value.toString())
                }
            }
            s.savedReview?.let { yield(it) }
            val legacy = runCatching { s.signalHistory?.let { JsonParser.parseString(it).asJsonArray } }.getOrNull()
            if (legacy != null) for (value in legacy) yield(value.toString())
        }
        for (raw in source) {
            val row = runCatching { validatedReview(raw) }.getOrNull() ?: continue
            // Include the complete payload so distinct historical classifications of the
            // same ephemeris remain intact, while mirrored preferences do not duplicate it.
            val key = java.security.MessageDigest.getInstance("SHA-256")
                .digest(row.toString().toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            if (keySeen.add(key)) yield(row)
        }
    }

    private val rawGson = com.google.gson.GsonBuilder().disableHtmlEscaping().serializeNulls().create()

    fun json(s: Snapshot): String = StringWriter().apply { writeJson(s, this) }.toString()

    fun writeJson(s: Snapshot, output: Writer) {
        val candidate=review(s)
        val root=JsonObject().apply {
            addProperty("schema","sintesys-planet-hunter-evidence/2")
            addProperty("status", when {
                candidate!=null || receipts(s).any() -> "LOCAL_REVIEW_NOT_CONFIRMED"
                monoScreens(s).any() -> "SINGLE_DIP_SCREEN_ONLY"
                else -> "NO_REVIEW_AVAILABLE"
            })
            addProperty("tess_product_provenance","STScI MAST SPOC 120-second PDCSAP, QUALITY=0; actual sampling recorded per product (native or legacy time-grouped)")
            addProperty("tess_bulk_source","https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html")
            addProperty("eb_catalog_source","https://archive.stsci.edu/hlsp/tess-ebs")
            addProperty("planet_catalog_source","https://exoplanetarchive.ipac.caltech.edu/TAP/")
            addProperty("record_scope","All retained validated signal receipts across TICs; previously discarded rows cannot be recovered")
            addProperty("exo_mast_tce_source","https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/")
            addProperty("catalog_disposition",candidate?.get("catalogDisposition")?.asString ?: if (candidate != null) "NOT_CHECKED" else "NO_REVIEW_AVAILABLE")
            addProperty("fap_status","UNAVAILABLE_NOT_ESTIMATED")
            add("period_uncertainty_days",JsonNull.INSTANCE)
            add("epoch_uncertainty_btjd_days",JsonNull.INSTANCE)
            add("depth_uncertainty_ppm",JsonNull.INSTANCE)
            add("duration_uncertainty_hours",JsonNull.INSTANCE)
            addProperty("uncertainty_status","NOT_ESTIMATED")
            addProperty("time_unit","BTJD days (BJD_TDB-2457000)")
            addProperty("duration_unit","hour")
            addProperty("depth_unit","ppm")
            addProperty("score_units","BLS SDE and odd/even/secondary diagnostics; descriptive, not FAP")
            addProperty("selected_pair_at_export",s.pair)
            addProperty("stored_run_status",s.status)
            addProperty("resolved_target_count",s.processed)
            addProperty("saved_review_count",s.savedCount)
            addProperty("exported_at_epoch_millis",s.exportedAt)
            add("candidate",candidate ?: JsonNull.INSTANCE)
            add("same_host_signal_history", runCatching {
                s.signalHistory?.let { JsonParser.parseString(it).asJsonArray }
            }.getOrNull() ?: com.google.gson.JsonArray())
            add("last_run_receipt",obj(s.lastSourceReceipt) ?: JsonNull.INSTANCE)
        }
        val header = gson.toJson(root).trimEnd()
        output.write(header.dropLast(1))
        output.write(",\n  \"signal_history\": [")
        var count = 0
        for (row in receipts(s)) {
            if (count++ > 0) output.write(",")
            output.write("\n    ")
            rawGson.toJson(row, output)
        }
        output.write("\n  ],\n  \"exported_signal_count\": $count,\n  \"single_dip_screens\": [")
        var monoCount = 0
        for (mono in monoScreens(s)) {
            if (monoCount++ > 0) output.write(",")
            output.write("\n    ")
            rawGson.toJson(mono, output)
        }
        output.write("\n  ]\n}\n")
    }

    private val monoFields = listOf("dipDepthPpm", "thresholdWidthLowerHours", "thresholdWidthUpperHours",
        "firstBelowBtjd", "lastBelowBtjd", "beforeBtjd", "afterBtjd", "belowThresholdCadences",
        "baselineRobustScatterResidual", "firstHalfMedianRelativeDepthPpm", "secondHalfMedianRelativeDepthPpm",
        "method", "durationStatus", "shapeStatus", "uncertaintyStatus")

    private fun monoScreens(s: Snapshot): Sequence<JsonObject> = sequence {
        for ((key, raw) in s.allStoredSignals.toSortedMap()) {
            if (!key.matches(Regex("mono_screen_[0-9a-f]{64}")) || raw !is String) continue
            val mono = runCatching { obj(raw)?.takeIf {
                it.get("scope")?.asString == "SINGLE_DIP_SCREEN_ONLY_NOT_A_CONFIRMED_EVENT" &&
                (it.get("periodDays")?.isJsonNull ?: true) &&
                it.get("candidateDips")?.takeIf { a -> a.isJsonArray }?.asJsonArray?.size() == 1
            } }.getOrNull() ?: continue
            yield(mono)
        }
    }

    fun csv(s: Snapshot): String = StringWriter().apply { writeCsv(s, this) }.toString()

    fun writeCsv(s: Snapshot, output: Writer) {
        val common=listOf("evidence_status","fap_status","period_uncertainty_days","epoch_uncertainty_btjd_days","depth_uncertainty_ppm","duration_uncertainty_hours",
            "uncertainty_status","score_units","selected_pair_at_export","stored_run_status","resolved_target_count",
            "saved_review_count","exported_at_epoch_millis","source_scope")
        val columns=common+scalars+provenance.map { "source_$it" }+listOf("full_signal_record_json", "scope_not_evaluated_json", "eb_withheld_json","single_dip_screen_json",
            "mono_epoch_btjd", "mono_sector", "mono_product_sha256")+monoFields.map { "mono_$it" }
        output.write(columns.joinToString(",",transform=::csv)+"\r\n")
        fun row(candidate: JsonObject?, mono: JsonObject? = null) {
            // Never mix a candidate with a subsequent run's provenance.
            val source=when {
                mono != null -> null
                candidate != null -> candidate.get("roster")?.takeIf { it.isJsonObject }?.asJsonObject
                else -> obj(s.lastSourceReceipt)
            }
            val values=listOf(if (mono!=null) "SINGLE_DIP_SCREEN_ONLY"
                else if (candidate!=null) "LOCAL_REVIEW_NOT_CONFIRMED"
                else if (source?.has("scopeNotEvaluated") == true || source?.has("ebWithheld") == true)
                    "RUN_SCOPE_NOT_CANDIDATE" else "NO_REVIEW_AVAILABLE",
                "UNAVAILABLE_NOT_ESTIMATED","","","","","NOT_ESTIMATED",
                if (mono!=null) "Isolated-dip threshold screen; depth and width descriptive, not a transit fit" else "BLS SDE and secondary/odd-even descriptive",
                s.pair,s.status,s.processed.toString(),s.savedCount.toString(),s.exportedAt.toString(),
                if (mono!=null) "single_dip_product" else if (candidate!=null) "candidate_roster" else "last_run")
            val dip = mono?.getAsJsonArray("candidateDips")?.get(0)?.takeIf { it.isJsonObject }?.asJsonObject
            val measurement = dip?.get("measurement")?.takeIf { it.isJsonObject }?.asJsonObject
            val payload=values+scalars.map { numberOrText(candidate ?: mono,it) }+provenance.map { numberOrText(source,it) }+
                listOf(candidate?.let { rawGson.toJson(it) }.orEmpty(),
                    source?.get("scopeNotEvaluated")?.let { rawGson.toJson(it) }.orEmpty(),
                    source?.get("ebWithheld")?.let { rawGson.toJson(it) }.orEmpty(),
                    mono?.let { rawGson.toJson(it) }.orEmpty()) +
                listOf("epochBtjd", "sector", "sha256").map { numberOrText(dip, it) } +
                monoFields.map { numberOrText(measurement, it) }
            output.write(payload.joinToString(",",transform=::csv)+"\r\n")
        }
        var written = false
        for (candidate in receipts(s)) { row(candidate); written = true }
        for (mono in monoScreens(s)) { row(null,mono); written = true }
        val lastRun = obj(s.lastSourceReceipt)
        if (!written || lastRun?.has("scopeNotEvaluated") == true || lastRun?.has("ebWithheld") == true)
            row(null)
    }
}
