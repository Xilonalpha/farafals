package com.synthesis.service.worker
import org.json.JSONObject

import java.io.Writer
import java.io.StringWriter
import com.google.gson.GsonBuilder
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonArray

/** No inferred FAP or uncertainty is ever added to local Hunter receipts. */
internal object PlanetHunterEvidenceExport {
    private val gson=GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create()

    data class Snapshot(
        val savedReview: String?, val lastSourceReceipt: String?, val pair: String,
        val status: String, val processed: Long, val savedCount: Long, val exportedAt: Long,
        val signalHistory: String? = null,
        val allStoredSignals: Map<String, *> = emptyMap<String, Any>(),
        val targetOutcomeDirectory: java.io.File? = null,
        val unpromotedDirectory: java.io.File? = null,
    )
    private val scalars=listOf("tic","sectorA","sectorB","fileA","fileB","shaA","shaB","nA","nB","period",
        "epoch","duration","searchPass","minSearchedPeriodDays","maxSearchedPeriodDays","gridPoints","gridPointLimit","gridDriftDaysPerStep","minRequiredEpochs","gridWorkSpent","gridWorkLimit","retainedA","retainedB","depth","sde","B_supported","B_covered","B_control_support","A_oddEven","B_oddEven",
        "A_secondary","B_secondary","holdoutEpochAnchoredGridHalfStepDriftMinutes","holdoutDriftScope","holdoutEphemerisCovarianceStatus","catalogs","catalogDisposition","signalAssessment","campaign","analysisRevision","tceListUrl","toiHostEntries","confirmedHostEntries","ebSha","reviewedAt","review")
    private val provenance=listOf("pair","archivesSha","previousCursor","indexIntersection","seedTargetScope","seedTargetCount","ebExcluded","lastTic","decision","legacyCursor","legacySameInputs","replayOldCohortSize","replayOldCohortDone")

    private fun obj(s: String?) = HunterEvidenceIdentity.obj(s)
    private fun review(s: Snapshot): JsonObject? = obj(s.savedReview)?.takeIf(HunterEvidenceIdentity::review)
    private fun lastRun(s: Snapshot): JsonObject? = obj(s.lastSourceReceipt)?.takeIf {
        HunterEvidenceIdentity.localProbabilityScope(it, allowLegacyNullStatus = true)
    }
    private const val TARGET_IDENTITY_SCOPE = "ARCHIVE_TIC_TARGET_APERTURE_NOT_VERIFIED_ASTROPHYSICAL_ORIGIN"
    private const val TARGET_OUTCOME_SCOPE = "LIVE_APPEND_ONLY_RECEIPT_SCAN_NOT_COMPLETE_CALIBRATION_ENDPOINT"
    private const val TARGET_SCORE_SCOPE = "OBSERVED_COMPLETED_BLS_GRIDS_ONLY_NO_FAMILY_MAXIMUM_OR_FAP"

    /** Use exactly the same raw-byte, structural and probability-scope checks
     * for JSON and CSV target outcome export. Legacy V1 receipts with no FPP,
     * NFPP or grid-maximum fields remain valid historical evidence. */
    private fun targetOutcomes(s: Snapshot, consume: (String,String,JsonObject) -> Unit): HunterTargetOutcomeReceipt.ReadSummary {
        val verifier=HunterTargetOutcomeReceipt.OperationalExportVerifier(s.targetOutcomeDirectory,s.unpromotedDirectory)
        return HunterTargetOutcomeReceipt.forEachVerified(s.targetOutcomeDirectory) { hash,raw ->
            val row=HunterEvidenceIdentity.obj(raw)?.takeIf {
                HunterEvidenceIdentity.text(it,"schema")=="SINTESYS_HUNTER_TARGET_OUTCOME_V1" &&
                    HunterEvidenceIdentity.text(it,"coverageClaim")=="PARTIAL_WORKER_RECEIPT_NOT_COMPLETE_CALIBRATION_ENDPOINT" &&
                    HunterEvidenceIdentity.text(it,"calibrationEndpointStatus")=="UNRESOLVED_NOT_FULL_WORKER" &&
                    HunterEvidenceIdentity.text(it,"fapStatus")=="UNAVAILABLE_NOT_ESTIMATED" &&
                    HunterEvidenceIdentity.text(it,"nullAdjudication")=="NOT_PERFORMED" &&
                    HunterEvidenceIdentity.localProbabilityScope(it) &&
                    (!it.has("terminalFamilyEndpoint") || runCatching {
                        HunterTargetOutcomeReceipt.validTerminalEndpointForExport(JSONObject(raw))
                    }.getOrDefault(false)) &&
                    (!it.has("operationalBinaryEndpoint") || runCatching {
                        HunterTargetOutcomeReceipt.validOperationalBinaryForExport(JSONObject(raw),verifier)
                    }.getOrDefault(false)) &&
                    (!it.has("analysisLaneTrace") ||
                        it.get("analysisLaneTrace")?.takeIf{ e -> e.isJsonObject }?.asJsonObject?.let { trace ->
                            HunterEvidenceIdentity.text(trace,"scope")=="OBSERVED_CURRENT_ATTEMPT_LANES_NOT_FULL_FAMILY" &&
                                HunterEvidenceIdentity.text(trace,"completeFamilyStatus")=="UNRESOLVED_NOT_FULL_WORKER" &&
                                trace.has("completeFamilyMaximum") && trace.get("completeFamilyMaximum").isJsonNull
                        } == true) &&
                    (!it.has("observedBlsGridScoreEvidence") ||
                        it.get("observedBlsGridScoreEvidence")?.takeIf { e -> e.isJsonObject }?.asJsonObject?.let { score ->
                            HunterEvidenceIdentity.text(score,"scope")==TARGET_SCORE_SCOPE &&
                                score.has("completeSearchFamilyMaximum") &&
                                score.get("completeSearchFamilyMaximum").isJsonNull &&
                                HunterEvidenceIdentity.text(score,"completeSearchFamilyMaximumStatus")=="UNAVAILABLE_FULL_FAMILY_NOT_CERTIFIED"
                        } == true)
            }
            if (row==null) false else {consume(hash,raw,row);true}
        }
    }

    private fun rejectedSelected(s: Snapshot): Int = if (s.savedReview != null && review(s) == null) 1 else 0
    private fun quarantineKeys(s: Snapshot): Int = s.allStoredSignals.keys.count { it.startsWith("signal_legacy_quarantine_") }

    private fun numberOrText(o: JsonObject?,name: String): String =
        o?.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    private fun csv(s: String): String {
        // CSV spreadsheet applications may execute formulas even inside quoted cells.
        // Do not change numeric measurements; guard nonnumeric values with active prefixes.
        val head = s.trimStart().firstOrNull()
        val numeric = s.matches(Regex("[-+]?[0-9]+(\\.[0-9]+)?([Ee][-+]?[0-9]+)?"))
        val safe = if (!numeric && (head in listOf('=', '+', '-', '@') ||
                s.firstOrNull() in listOf('\t', '\r', '\n'))) "'$s" else s
        return "\"" + safe.replace("\"","\"\"") + "\""
    }

    fun filename(s: Snapshot, extension: String): String {
        require(extension == "csv" || extension == "json")
        val id=review(s)?.let { HunterEvidenceIdentity.integer(it,"tic") }
        return if (id!=null) "SINTESYS-Hunter-TIC-$id.$extension" else "SINTESYS-Hunter-provenienta.$extension"
    }

    private val savedRowKey = Regex("review_([0-9]+)")
    private val savedHistoryKey = Regex("signal_reviews_([0-9]+)")

    private fun hotRows(raw: String?, expectedTic: Long?): Sequence<JsonObject> =
        hotRows(HunterEvidenceIdentity.array(raw), expectedTic)

    private fun hotRows(entries: JsonArray?, expectedTic: Long?): Sequence<JsonObject> =
        entries?.asSequence().orEmpty().filter { it.isJsonObject }.map { it.asJsonObject }
            .filter { HunterEvidenceIdentity.review(it) &&
                (expectedTic == null || HunterEvidenceIdentity.integer(it,"tic") == expectedTic) }

    private class ArchiveAudit(
        var verifiedKeys: Long = 0, var rejectedEntries: Long = 0,
        var rejectedLegacyKeys: Long = 0, var rejectedMonoKeys: Long = 0,
    )

    private fun receipts(s: Snapshot, audit: ArchiveAudit = ArchiveAudit()): Sequence<JsonObject> = sequence {
        val keySeen = hashSetOf<String>()
        val source = sequence {
            for ((k,v) in s.allStoredSignals.toSortedMap()) {
                if (k.startsWith("signal_archive_")) {
                    val archive = (v as? String)?.let { HunterEvidenceIdentity.archiveRow(k,it) }
                    if (archive != null) {
                        audit.verifiedKeys++
                        yield(archive)
                    } else audit.rejectedEntries++
                    continue
                }
                val rowTic = savedRowKey.matchEntire(k)?.groupValues?.get(1)?.toLongOrNull()
                val historyTic = savedHistoryKey.matchEntire(k)?.groupValues?.get(1)?.toLongOrNull()
                when {
                    k.startsWith("review_") -> {
                        val row = obj(v as? String)?.takeIf { rowTic != null &&
                            HunterEvidenceIdentity.review(it) && HunterEvidenceIdentity.integer(it,"tic") == rowTic }
                        if (row == null) audit.rejectedLegacyKeys++ else yield(row)
                    }
                    k.startsWith("signal_reviews_") -> {
                        val entries = HunterEvidenceIdentity.array(v as? String)
                        if (historyTic == null || entries == null) audit.rejectedLegacyKeys++
                        else {
                            var accepted = 0
                            for (row in hotRows(entries, historyTic)) { accepted++; yield(row) }
                            if (accepted != entries.size()) audit.rejectedLegacyKeys++
                        }
                    }
                }
            }
            review(s)?.let { yield(it) }
            // Unkeyed history has no trustworthy host without a valid selected latest review.
            val expected = review(s)?.let { HunterEvidenceIdentity.integer(it,"tic") }
            if (expected != null) yieldAll(hotRows(s.signalHistory,expected))
        }
        for (row in source) if (keySeen.add(HunterEvidenceIdentity.canonicalHash(row))) yield(row)
    }

    private val rawGson = com.google.gson.GsonBuilder().disableHtmlEscaping().serializeNulls().create()

    /** Include every verified historical unpromoted receipt, not just the
     * last run's diagnostics. A missing legacy FAP field is not a probability.
     * Hash/JSON/schema checks verify local bytes only, not the underlying FITS. */
    private fun unpromoted(s: Snapshot, consume: (String,String,JsonObject)->Unit) =
        HunterTargetOutcomeReceipt.forEachVerified(s.unpromotedDirectory){hash,raw->
            val row=HunterEvidenceIdentity.obj(raw)?.takeIf {
                (HunterEvidenceIdentity.text(it,"schema")=="SINTESYS_HUNTER_UNPROMOTED_V1" ||
                    HunterEvidenceIdentity.text(it,"schema")=="SINTESYS_HUNTER_PREHISTORY_CANDIDATE_V1" &&
                    runCatching { HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(JSONObject(raw)) }.getOrDefault(false)) &&
                    (HunterEvidenceIdentity.integer(it,"tic") ?: 0L)>0L &&
                    it.get("diagnostic")?.isJsonObject==true &&
                    HunterEvidenceIdentity.localProbabilityScope(it, allowLegacyNullStatus = true)
            }
            if(row==null) false else {consume(hash,raw,row);true}
        }

    fun json(s: Snapshot): String = StringWriter().apply { writeJson(s, this) }.toString()

    fun writeJson(s: Snapshot, output: Writer) {
        val candidate=review(s)
        val archiveAudit = ArchiveAudit()
        val rows = receipts(s, archiveAudit).iterator()
        val monos = monoScreens(s, archiveAudit).iterator()
        val root=JsonObject().apply {
            addProperty("schema","sintesys-planet-hunter-evidence/2")
            add("exporter_build",rawGson.toJsonTree(com.synthesis.AppBuildIdentity.current.fields()))
            addProperty("status", when {
                candidate!=null || rows.hasNext() -> "LOCAL_REVIEW_NOT_CONFIRMED"
                monos.hasNext() -> "SINGLE_DIP_SCREEN_ONLY"
                else -> "NO_REVIEW_AVAILABLE"
            })
            addProperty("tess_product_provenance","See each review's discoveryProducts and validationProducts, or the mono product receipt; legacy omissions are unknown")
            addProperty("tess_bulk_source","https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html")
            addProperty("eb_catalog_source","https://archive.stsci.edu/hlsp/tess-ebs")
            addProperty("planet_catalog_source","https://exoplanetarchive.ipac.caltech.edu/TAP/")
            addProperty("record_scope","Structurally validated retained signal receipts across TICs; previously discarded rows cannot be recovered")
            addProperty("archive_integrity_scope","RAW_RECEIPT_SHA256_KEYS_CHECKED_CANONICAL_JSON_DEDUP; FITS_BYTES_NOT_RECHECKED")
            addProperty("candidate_product_linkage",candidate?.let(HunterEvidenceIdentity::reviewProvenance) ?: "NONE")
            addProperty("target_identity_scope",TARGET_IDENTITY_SCOPE)
            addProperty("rejected_selected_review_count",rejectedSelected(s))
            addProperty("retained_legacy_quarantine_key_count",quarantineKeys(s))
            addProperty("rejected_review_scope","UNVERIFIED_OR_MALFORMED_STORAGE_EXCLUDED_FROM_TRUSTED_REVIEWS; ORIGINAL_RAW_STORAGE_NOT_REWRITTEN")
            addProperty("exo_mast_tce_source","https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/")
            addProperty("catalog_disposition",candidate?.let { HunterEvidenceIdentity.text(it,"catalogDisposition") } ?: if (candidate != null) "NOT_CHECKED" else "NO_REVIEW_AVAILABLE")
            addProperty("fap_status","UNAVAILABLE_NOT_ESTIMATED")
            addProperty("fpp_status","UNAVAILABLE_NOT_ESTIMATED")
            addProperty("nfpp_status","UNAVAILABLE_NOT_ESTIMATED")
            add("probability_semantics",JsonObject().apply {
                addProperty("FAP","Noise/systematics false alarm for the complete search procedure")
                addProperty("FPP","Astrophysical false-positive posterior conditional on signal and scenario model")
                addProperty("NFPP","Nearby-source false-positive posterior conditional on signal and scenario model")
            })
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
            val selectedTic = candidate?.let { HunterEvidenceIdentity.integer(it,"tic") }
            val hostHistory = com.google.gson.JsonArray()
            if (selectedTic != null) hotRows(s.signalHistory,selectedTic)
                .distinctBy(HunterEvidenceIdentity::canonicalHash).forEach(hostHistory::add)
            add("same_host_signal_history", hostHistory)
            add("last_run_receipt",lastRun(s) ?: JsonNull.INSTANCE)
        }
        val header = gson.toJson(root).trimEnd()
        output.write(header.dropLast(1))
        output.write(",\n  \"signal_history\": [")
        var count = 0
        for (row in rows) {
            if (count++ > 0) output.write(",")
            output.write("\n    ")
            rawGson.toJson(row, output)
        }
        output.write("\n  ],\n  \"exported_signal_count\": $count," +
            "\n  \"verified_archive_receipt_key_count\": ${archiveAudit.verifiedKeys}," +
            "\n  \"rejected_archive_receipt_count\": ${archiveAudit.rejectedEntries},\n  \"single_dip_screens\": [")
        var monoCount = 0
        for (mono in monos) {
            if (monoCount++ > 0) output.write(",")
            output.write("\n    ")
            rawGson.toJson(mono.deepCopy().apply {
                addProperty("exported_product_linkage", HunterEvidenceIdentity.monoProvenance(mono))
            }, output)
        }
        output.write("\n  ],\n  \"rejected_legacy_storage_key_count\": ${archiveAudit.rejectedLegacyKeys}," +
            "\n  \"rejected_mono_storage_key_count\": ${archiveAudit.rejectedMonoKeys},\n  \"target_outcome_receipts\": [")
        var outcomes = 0L
        val outcomeAudit = targetOutcomes(s) { hash,raw,row ->
            if(outcomes++>0) output.write(",")
            output.write("\n    ")
            rawGson.toJson(JsonObject().apply {
                addProperty("verified_target_outcome_sha256",hash)
                addProperty("sha_scope","UTF8_ORIGINAL_RECEIPT_FILE_BYTES")
                addProperty("raw_receipt_json",raw)
                addProperty("fits_bytes_rechecked_on_export",false)
                add("receipt",row)
            },output)
        }
        output.write("\n  ],\n  \"operational_roster_records\": [")
        var rosterRows=0L
        val rosterAudit=HunterTargetOutcomeReceipt.forEachRoster(s.targetOutcomeDirectory){hash,row->
            if(rosterRows++>0)output.write(",")
            output.write("\n    ")
            rawGson.toJson(JsonObject().apply {
                addProperty("verified_roster_manifest_sha256",hash)
                add("record",com.google.gson.JsonParser.parseString(row.toString()))
            },output)
        }
        output.write("\n  ],\n  \"operational_roster_manifest_count\": "+rosterAudit.verified+
            ",\n  \"operational_roster_rejected_count\": "+rosterAudit.rejected+
            ",\n  \"operational_roster_member_count\": "+rosterAudit.memberRows)
        output.write(",\n  \"coverage_priority_plan_records\": [")
        var priorityRows=0L
        val priorityAudit=HunterTargetOutcomeReceipt.forEachPriorityPlan(s.targetOutcomeDirectory){hash,row->
            if(priorityRows++>0)output.write(",")
            output.write("\n    ")
            rawGson.toJson(JsonObject().apply{
                addProperty("verified_priority_plan_sha256",hash)
                add("record",com.google.gson.JsonParser.parseString(row.toString()))
            },output)
        }
        output.write("\n  ],\n  \"coverage_priority_plan_count\": "+priorityAudit.verified+
            ",\n  \"coverage_priority_plan_rejected_count\": "+priorityAudit.rejected+
            ",\n  \"coverage_priority_plan_member_count\": "+priorityAudit.memberRows)
        output.write(",\n  \"target_outcome_export_scope\": \"LIVE_APPEND_ONLY_RECEIPT_SCAN_NOT_COMPLETE_CALIBRATION_ENDPOINT\"," +
            "\n  \"target_outcome_directory_present\": ${outcomeAudit.directoryPresent}," +
            "\n  \"target_outcome_receipt_count\": ${outcomeAudit.verified}," +
            "\n  \"target_outcome_rejected_count\": ${outcomeAudit.rejected}," +
            "\n  \"target_outcome_oversized_count\": ${outcomeAudit.oversized}," +
            "\n  \"target_outcome_unreadable_shards\": ${outcomeAudit.unreadableShards},\n  \"unpromoted_signal_receipts\": [")
        var rejectedReviewRows=0L
        val reviewAudit=unpromoted(s){hash,raw,row->
            if(rejectedReviewRows++>0) output.write(",")
            output.write("\n    ")
            rawGson.toJson(JsonObject().apply {
                addProperty("verified_unpromoted_receipt_sha256",hash)
                addProperty("sha_scope","UTF8_ORIGINAL_RECEIPT_FILE_BYTES")
                addProperty("raw_receipt_json",raw)
                addProperty("fits_bytes_rechecked_on_export",false)
                addProperty("export_classification",if(HunterEvidenceIdentity.text(row,"schema")=="SINTESYS_HUNTER_PREHISTORY_CANDIDATE_V1")
                    "PREHISTORY_CANDIDATE_RAW_EVIDENCE_NOT_A_CONFIRMED_PLANET" else "UNPROMOTED_SIGNAL_REVIEW_NOT_A_CONFIRMED_PLANET")
                add("receipt",row)
            },output)
        }
        output.write("\n  ],\n  \"unpromoted_signal_export_scope\": \"LIVE_APPEND_ONLY_REVIEW_RECEIPTS_NOT_A_CALIBRATION_POPULATION\","+
            "\n  \"unpromoted_signal_directory_present\": ${reviewAudit.directoryPresent},"+
            "\n  \"unpromoted_signal_receipt_count\": ${reviewAudit.verified},"+
            "\n  \"unpromoted_signal_rejected_count\": ${reviewAudit.rejected},"+
            "\n  \"unpromoted_signal_oversized_count\": ${reviewAudit.oversized},"+
            "\n  \"unpromoted_signal_unreadable_shards\": ${reviewAudit.unreadableShards}\n}\n")
    }

    private val monoFields = listOf("dipDepthPpm", "thresholdWidthLowerHours", "thresholdWidthUpperHours",
        "firstBelowBtjd", "lastBelowBtjd", "beforeBtjd", "afterBtjd", "belowThresholdCadences",
        "baselineRobustScatterResidual", "firstHalfMedianRelativeDepthPpm", "secondHalfMedianRelativeDepthPpm",
        "method", "durationStatus", "shapeStatus", "uncertaintyStatus")

    private fun monoScreens(s: Snapshot, audit: ArchiveAudit): Sequence<JsonObject> = sequence {
        val seen = hashSetOf<String>()
        for ((key, raw) in s.allStoredSignals.toSortedMap()) {
            if (!key.startsWith("mono_screen_")) continue
            // Mono preference keys bind campaign inputs, not the serialized payload.
            val mono = if (key.matches(Regex("mono_screen_[0-9a-f]{64}")))
                obj(raw as? String)?.takeIf(HunterEvidenceIdentity::mono) else null
            if (mono == null) { audit.rejectedMonoKeys++; continue }
            if (seen.add(HunterEvidenceIdentity.canonicalHash(mono))) yield(mono)
        }
    }

    fun csv(s: Snapshot): String = StringWriter().apply { writeCsv(s, this) }.toString()

    fun writeCsv(s: Snapshot, output: Writer) {
        val common=listOf("evidence_status","fap_status","period_uncertainty_days","epoch_uncertainty_btjd_days","depth_uncertainty_ppm","duration_uncertainty_hours",
            "uncertainty_status","score_units","selected_pair_at_export","stored_run_status","resolved_target_count",
            "saved_review_count","exported_at_epoch_millis","source_scope")
        val buildFields=com.synthesis.AppBuildIdentity.current.fields()
        val columns=common+buildFields.keys.map { "exporter_$it" }+scalars+provenance.map { "source_$it" }+listOf("full_signal_record_json", "scope_not_evaluated_json", "eb_withheld_json","single_dip_screen_json",
            "mono_epoch_btjd", "mono_sector", "mono_product_sha256")+monoFields.map { "mono_$it" }+
            listOf("declared_product_linkage", "fits_bytes_rechecked_on_export",
                "verified_unpromoted_receipt_sha256","unpromoted_signal_record_json",
                "unpromoted_signal_rejected_count","unpromoted_signal_oversized_count","unpromoted_signal_unreadable_shards",
                "fpp_status","nfpp_status",
                "rejected_archive_receipt_count", "rejected_legacy_storage_key_count", "rejected_mono_storage_key_count",
                "target_identity_scope", "rejected_selected_review_count", "retained_legacy_quarantine_key_count", "rejected_review_scope")+
            listOf("verified_target_outcome_sha256","target_outcome_record_json","target_outcome_receipt_event",
                "target_outcome_export_scope","target_outcome_receipt_count","target_outcome_rejected_count",
                 "target_outcome_oversized_count","target_outcome_unreadable_shards","target_outcome_directory_present",
                "verified_roster_manifest_sha256","operational_roster_record_json","operational_roster_manifest_count",
                "operational_roster_rejected_count","operational_roster_member_count",
                "verified_priority_plan_sha256","coverage_priority_plan_record_json","coverage_priority_plan_count",
                "coverage_priority_plan_rejected_count","coverage_priority_plan_member_count")
        output.write(columns.joinToString(",",transform=::csv)+"\r\n")
        fun row(candidate: JsonObject?, mono: JsonObject? = null) {
            // Never mix a candidate with a subsequent run's provenance.
            val source=when {
                mono != null -> null
                candidate != null -> candidate.get("roster")?.takeIf { it.isJsonObject }?.asJsonObject
                else -> lastRun(s)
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
            val payload=values+buildFields.values.map { it.orEmpty() }+scalars.map { numberOrText(candidate ?: mono,it) }+provenance.map { numberOrText(source,it) }+
                listOf(candidate?.let { rawGson.toJson(it) }.orEmpty(),
                    source?.get("scopeNotEvaluated")?.let { rawGson.toJson(it) }.orEmpty(),
                    source?.get("ebWithheld")?.let { rawGson.toJson(it) }.orEmpty(),
                    mono?.let { rawGson.toJson(it) }.orEmpty()) +
                listOf("epochBtjd", "sector", "sha256").map { numberOrText(dip, it) } +
                monoFields.map { numberOrText(measurement, it) } +
                listOf(candidate?.let(HunterEvidenceIdentity::reviewProvenance) ?:
                    mono?.let(HunterEvidenceIdentity::monoProvenance).orEmpty(), "false")
            output.write((payload + List(5){""} + listOf("UNAVAILABLE_NOT_ESTIMATED","UNAVAILABLE_NOT_ESTIMATED") + List(3){""} +
                    listOf(if (candidate != null || mono != null) TARGET_IDENTITY_SCOPE else "", "", "", "") +
                    List(19){""}).joinToString(",",transform=::csv)+"\r\n")
        }
        val audit = ArchiveAudit()
        var written = false
        for (candidate in receipts(s, audit)) { row(candidate); written = true }
        for (mono in monoScreens(s, audit)) { row(null,mono); written = true }
        val lastRun = lastRun(s)
        if (!written || lastRun?.has("scopeNotEvaluated") == true || lastRun?.has("ebWithheld") == true)
            row(null)
        val unpromotedAudit=unpromoted(s){hash,raw,record->
            val values=MutableList(columns.size){""}
            fun field(k:String,v:String){values[columns.indexOf(k)]=v}
            val prehistory=HunterEvidenceIdentity.text(record,"schema")=="SINTESYS_HUNTER_PREHISTORY_CANDIDATE_V1"
            field("evidence_status",if(prehistory)"PREHISTORY_CANDIDATE_RAW_EVIDENCE_NOT_A_CONFIRMED_PLANET" else "UNPROMOTED_SIGNAL_REVIEW_NOT_A_CONFIRMED_PLANET")
            field("fap_status","UNAVAILABLE_NOT_ESTIMATED")
            field("fpp_status","UNAVAILABLE_NOT_ESTIMATED")
            field("nfpp_status","UNAVAILABLE_NOT_ESTIMATED")
            field("source_scope",if(prehistory)"verified_prehistory_candidate_receipt" else "verified_unpromoted_receipt")
            field("tic",numberOrText(record,"tic"))
            field("campaign",numberOrText(record,"campaign"))
            field("analysisRevision",numberOrText(record,"analysisRevision"))
            field("verified_unpromoted_receipt_sha256",hash)
            field("unpromoted_signal_record_json",raw)
            field("fits_bytes_rechecked_on_export","false")
            field("target_identity_scope",TARGET_IDENTITY_SCOPE)
            buildFields.values.forEachIndexed{index,value->values[common.size+index]=value.orEmpty()}
            output.write(values.joinToString(",",transform=::csv)+"\r\n")
        }
        val outcomeAudit=targetOutcomes(s){hash,raw,record->
            val values=MutableList(columns.size){""}
            fun field(k:String,v:String){values[columns.indexOf(k)]=v}
            field("evidence_status","TARGET_OUTCOME_NOT_COMPLETE_CALIBRATION_ENDPOINT")
            field("fap_status","UNAVAILABLE_NOT_ESTIMATED")
            field("fpp_status","UNAVAILABLE_NOT_ESTIMATED")
            field("nfpp_status","UNAVAILABLE_NOT_ESTIMATED")
            field("source_scope","verified_target_outcome_receipt")
            field("tic",numberOrText(record,"tic"))
            field("campaign",numberOrText(record,"campaign"))
            field("verified_target_outcome_sha256",hash)
            field("target_outcome_record_json",raw)
            field("target_outcome_receipt_event",numberOrText(record,"event"))
            field("target_outcome_export_scope",TARGET_OUTCOME_SCOPE)
            field("fits_bytes_rechecked_on_export","false")
            field("target_identity_scope",TARGET_IDENTITY_SCOPE)
            buildFields.values.forEachIndexed{index,value->values[common.size+index]=value.orEmpty()}
            output.write(values.joinToString(",",transform=::csv)+"\r\n")
        }
        val rosterAudit=HunterTargetOutcomeReceipt.forEachRoster(s.targetOutcomeDirectory){hash,record->
            val values=MutableList(columns.size){""}
            fun field(k:String,v:String){values[columns.indexOf(k)]=v}
            field("evidence_status","OPERATIONAL_ROSTER_NOT_FROZEN_NULL_CONTROL")
            field("source_scope","verified_operational_roster_manifest")
            field("verified_roster_manifest_sha256",hash)
            field("operational_roster_record_json",record.toString())
            field("tic",record.optLong("tic",0L).takeIf{it>0}?.toString().orEmpty())
            field("fap_status","UNAVAILABLE_NOT_ESTIMATED")
            field("fpp_status","UNAVAILABLE_NOT_ESTIMATED")
            field("nfpp_status","UNAVAILABLE_NOT_ESTIMATED")
            output.write(values.joinToString(",",transform=::csv)+"\r\n")
        }
        val priorityAudit=HunterTargetOutcomeReceipt.forEachPriorityPlan(s.targetOutcomeDirectory){hash,record->
            val values=MutableList(columns.size){""}
            fun field(k:String,v:String){values[columns.indexOf(k)]=v}
            field("evidence_status","FROZEN_METADATA_COVERAGE_PRIORITY_PLAN_NOT_EXECUTION_ORDER")
            field("source_scope","verified_coverage_priority_plan")
            field("verified_priority_plan_sha256",hash)
            field("coverage_priority_plan_record_json",record.toString())
            field("tic",record.optLong("tic",0L).takeIf{it>0}?.toString().orEmpty())
            field("fap_status","UNAVAILABLE_NOT_ESTIMATED")
            field("fpp_status","UNAVAILABLE_NOT_ESTIMATED")
            field("nfpp_status","UNAVAILABLE_NOT_ESTIMATED")
            output.write(values.joinToString(",",transform=::csv)+"\r\n")
        }
        // Separate directory-level diagnostics, never conflate with a target or null count.
        if (s.targetOutcomeDirectory != null) {
            val values=MutableList(columns.size){""}
            fun field(k:String,v:String){values[columns.indexOf(k)]=v}
            field("evidence_status","TARGET_OUTCOME_EXPORT_DIRECTORY_AUDIT")
            field("target_outcome_export_scope",TARGET_OUTCOME_SCOPE)
            field("operational_roster_manifest_count",rosterAudit.verified.toString())
            field("operational_roster_rejected_count",rosterAudit.rejected.toString())
            field("operational_roster_member_count",rosterAudit.memberRows.toString())
            field("coverage_priority_plan_count",priorityAudit.verified.toString())
            field("coverage_priority_plan_rejected_count",priorityAudit.rejected.toString())
            field("coverage_priority_plan_member_count",priorityAudit.memberRows.toString())
            field("target_outcome_receipt_count",outcomeAudit.verified.toString())
            field("target_outcome_rejected_count",outcomeAudit.rejected.toString())
            field("target_outcome_oversized_count",outcomeAudit.oversized.toString())
            field("target_outcome_unreadable_shards",outcomeAudit.unreadableShards.toString())
            field("target_outcome_directory_present",outcomeAudit.directoryPresent.toString())
            buildFields.values.forEachIndexed{index,value->values[common.size+index]=value.orEmpty()}
            output.write(values.joinToString(",",transform=::csv)+"\r\n")
        }
        if (audit.rejectedEntries != 0L || audit.rejectedLegacyKeys != 0L || audit.rejectedMonoKeys != 0L ||
            unpromotedAudit.rejected != 0L || unpromotedAudit.oversized != 0L || unpromotedAudit.unreadableShards != 0 ||
            rejectedSelected(s) != 0 || quarantineKeys(s) != 0) {
            val diagnostic = MutableList(columns.size) { "" }
            diagnostic[0] = "RETAINED_STORAGE_KEYS_REJECTED_FROM_EXPORT"
            buildFields.values.forEachIndexed { index, value -> diagnostic[common.size+index]=value.orEmpty() }
            diagnostic[columns.indexOf("rejected_archive_receipt_count")] = audit.rejectedEntries.toString()
            diagnostic[columns.indexOf("rejected_legacy_storage_key_count")] = audit.rejectedLegacyKeys.toString()
            diagnostic[columns.indexOf("rejected_mono_storage_key_count")] = audit.rejectedMonoKeys.toString()
            diagnostic[columns.indexOf("rejected_selected_review_count")] = rejectedSelected(s).toString()
            diagnostic[columns.indexOf("retained_legacy_quarantine_key_count")] = quarantineKeys(s).toString()
            diagnostic[columns.indexOf("rejected_review_scope")] = "UNVERIFIED_OR_MALFORMED_STORAGE_EXCLUDED_FROM_TRUSTED_REVIEWS; ORIGINAL_RAW_STORAGE_NOT_REWRITTEN"
            diagnostic[columns.indexOf("unpromoted_signal_rejected_count")]=unpromotedAudit.rejected.toString()
            diagnostic[columns.indexOf("unpromoted_signal_oversized_count")]=unpromotedAudit.oversized.toString()
            diagnostic[columns.indexOf("unpromoted_signal_unreadable_shards")]=unpromotedAudit.unreadableShards.toString()
            output.write(diagnostic.joinToString(",", transform = ::csv) + "\r\n")
        }
    }
}
