package com.synthesis.service.worker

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
    )
    private val scalars=listOf("tic","sectorA","sectorB","fileA","fileB","shaA","shaB","nA","nB","period",
        "epoch","duration","searchPass","gridWorkSpent","gridWorkLimit","retainedA","retainedB","depth","sde","B_supported","B_covered","B_control_support","A_oddEven","B_oddEven",
        "A_secondary","B_secondary","catalogs","catalogDisposition","tceListUrl","toiHostEntries","confirmedHostEntries","ebSha","reviewedAt","review")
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

    fun json(s: Snapshot): String {
        val candidate=review(s)
        val root=JsonObject().apply {
            addProperty("schema","sintesys-planet-hunter-evidence/1")
            addProperty("status",if (candidate!=null) "LOCAL_REVIEW_NOT_CONFIRMED" else "NO_REVIEW_AVAILABLE")
            addProperty("tess_product_provenance","STScI MAST SPOC native 120-second PDCSAP, QUALITY=0; verify FITS TIC/sector headers")
            addProperty("tess_bulk_source","https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html")
            addProperty("eb_catalog_source","https://archive.stsci.edu/hlsp/tess-ebs")
            addProperty("planet_catalog_source","https://exoplanetarchive.ipac.caltech.edu/TAP/")
            addProperty("record_scope",if (candidate!=null) "Frozen most recent saved candidate; latest run receipt is separate" else "Provenance and progress only, no candidate")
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
        return gson.toJson(root)+"\n"
    }

    fun csv(s: Snapshot): String {
        val candidate=review(s)
        val source=candidate?.get("roster")?.takeIf { it.isJsonObject }?.asJsonObject ?: obj(s.lastSourceReceipt)
        val common=listOf("evidence_status","fap_status","period_uncertainty_days","epoch_uncertainty_btjd_days","depth_uncertainty_ppm","duration_uncertainty_hours",
            "uncertainty_status","score_units","selected_pair_at_export","stored_run_status","resolved_target_count",
            "saved_review_count","exported_at_epoch_millis","source_scope")
        val values=listOf(if (candidate!=null) "LOCAL_REVIEW_NOT_CONFIRMED" else "NO_REVIEW_AVAILABLE",
            "UNAVAILABLE_NOT_ESTIMATED","","","","","NOT_ESTIMATED","BLS SDE and secondary/odd-even descriptive",
            s.pair,s.status,s.processed.toString(),s.savedCount.toString(),s.exportedAt.toString(),
            if (candidate!=null) "candidate_roster" else "last_run")
        val columns=common+scalars+provenance.map { "source_$it" }
        val payload=values+scalars.map { numberOrText(candidate,it) }+provenance.map { numberOrText(source,it) }
        return columns.joinToString(",",transform=::csv)+"\r\n"+payload.joinToString(",",transform=::csv)+"\r\n"
    }
}
