package com.synthesis.service.worker

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/** Operational receipt only; no null label, complete-family assertion or FAP. */
internal object HunterTargetOutcomeReceipt {
    private val gridKeys = listOf("band","pass","minimumDays","maximumDays","requestedGridPoints",
        "completedGridPoints","remainingGridPoints","requiredGridPoints","executed","reason","phase")
    fun compactGrid(value: JSONObject): JSONObject = JSONObject().apply {
        gridKeys.forEach { if (value.has(it)) put(it,value.opt(it) ?: JSONObject.NULL) }
    }
    data class ReadSummary(val directoryPresent: Boolean, var verified: Long = 0, var rejected: Long = 0,
                           var unreadableShards: Int = 0, var oversized: Long = 0)
    /** One immutable receipt at a time; oversized/corrupt records stay on
     * disk and are counted explicitly. This is a live scan, not a frozen roster. */
    fun forEachVerified(root: File?, consume: (String,String) -> Boolean): ReadSummary {
        val dir=root?.toPath()
        val stats=ReadSummary(dir != null && Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))
        if (!stats.directoryPresent || dir == null) return stats
        val maxBytes=8*1024*1024
        for (i in 0..255) {
            val prefix="%02x".format(i)
            val shard=dir.resolve(prefix)
            if (!Files.exists(shard,LinkOption.NOFOLLOW_LINKS)) continue
            if (!Files.isDirectory(shard,LinkOption.NOFOLLOW_LINKS)) { stats.unreadableShards++; continue }
            val stream=try { Files.newDirectoryStream(shard,"*.json") }
                catch(_:IOException){stats.unreadableShards++;continue}
            try {
                stream.use { files ->
                    for(path in files) {
                        val name=path.fileName.toString()
                        val hash=name.removeSuffix(".json")
                        if (!hash.matches(Regex("[0-9a-f]{64}")) || !hash.startsWith(prefix) ||
                            !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) { stats.rejected++; continue }
                        // A single record over this defensive export memory limit is
                        // not silently truncated; the raw file remains conserved.
                        val size=try{Files.size(path)}catch(_:IOException){stats.rejected++;continue}
                        if(size>maxBytes){stats.oversized++;continue}
                        val bytes=try {
                            Files.newInputStream(path).use { stream ->
                                val out=ByteArrayOutputStream()
                                val buffer=ByteArray(8192)
                                var n=stream.read(buffer)
                                while(n>=0 && out.size()+n<=maxBytes) { out.write(buffer,0,n);n=stream.read(buffer) }
                                if(n>=0) null else out.toByteArray()
                            }
                        } catch(_:IOException){stats.rejected++;continue}
                        if(bytes==null){stats.oversized++;continue}
                        val actual=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(it) }
                        if(actual!=hash){stats.rejected++;continue}
                        // Do not catch output writer failures: a partial export is not a successful export.
                        val raw=try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
                            catch(_:java.nio.charset.CharacterCodingException){stats.rejected++;continue}
                        if (consume(hash,raw)) stats.verified++ else stats.rejected++
                    }
                }
            } catch(_:java.nio.file.DirectoryIteratorException){ stats.unreadableShards++ }
            // Other IO errors, including output failures, propagate to the exporter.
        }
        return stats
    }
    /** Recover the terminal receipt from the exact durable precommit recorded
     * by the same transaction that advanced the scientific cursor.
     * A retry after a process death must not repeat the committed science.
     * The derived bytes are deterministic on the same JSON implementation. */
    fun committedFromPrecommit(
        root: File, precommitSha: String, tic: Long, campaign: String,
        seedPair: String, sourceDigest: String,
    ): ByteArray {
        require(precommitSha.matches(Regex("[0-9a-f]{64}")) && tic > 0)
        val path = root.toPath().resolve(precommitSha.take(2)).resolve("$precommitSha.json")
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 8L * 1024 * 1024)
            throw IOException("Missing or oversized Hunter precommit")
        val bytes = Files.readAllBytes(path)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (actual != precommitSha) throw IOException("Hunter precommit integrity")
        val record = try {
            JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
        } catch (e: Exception) {
            throw IOException("Invalid Hunter precommit", e)
        }
        if (record.optString("schema") != "SINTESYS_HUNTER_TARGET_OUTCOME_V1" ||
            record.optString("event") != "WORKER_RETURNED_PRECOMMIT" ||
            !record.isNull("relatedPrecommitSha256") ||
            record.optLong("tic") != tic || record.optString("campaign") != campaign ||
            record.optString("seedPair") != seedPair || record.optString("inputIdentity") != sourceDigest)
            throw IOException("Hunter precommit scope mismatch")
        return record.put("event", "CURSOR_COMMITTED")
            .put("relatedPrecommitSha256", precommitSha).toString().toByteArray(Charsets.UTF_8)
    }

    fun build(
        tic: Long, campaign: String, seedPair: String, sourceDigest: String, writer: JSONObject,
        selectedPlan: JSONObject, products: JSONArray, gridReceipts: List<JSONObject>,
        pendingGrid: JSONObject?, event: String, scientificDecision: String?,
        cursorDisposition: String?, candidateCount: Int?, dedupCount: Int?,
        catalogAlertEligibleCount: Int?, preflight: JSONObject?,
        diagnosticType: String? = null, precommitSha: String? = null,
    ): JSONObject {
        require(tic>0 && campaign.isNotBlank() && seedPair.isNotBlank() && sourceDigest.isNotBlank())
        require(event in setOf("WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED","UNRESOLVED_PENDING_GRID",
            "UNRESOLVED_CAMPAIGN_PREFLIGHT","UNRESOLVED_WORKER_EXCEPTION"))
        require(if (event=="CURSOR_COMMITTED") precommitSha?.matches(Regex("[0-9a-f]{64}"))==true else precommitSha==null)
        require(listOf(candidateCount,dedupCount,catalogAlertEligibleCount).all{it==null||it>=0})
        require(candidateCount==null||dedupCount==null||dedupCount<=candidateCount)
        require(dedupCount==null||catalogAlertEligibleCount==null||catalogAlertEligibleCount<=dedupCount)
        return JSONObject().put("schema","SINTESYS_HUNTER_TARGET_OUTCOME_V1")
            .put("tic",tic).put("campaign",campaign).put("seedPair",seedPair)
            .put("inputIdentity",sourceDigest)
            .put("inputIdentitySha256",MessageDigest.getInstance("SHA-256").digest(sourceDigest.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) })
            .put("receiptWriterBuild",writer).put("selectedPlan",selectedPlan)
            .put("verifiedProducts",products).put("completedGrids",JSONArray(gridReceipts.map(::compactGrid)))
            .put("pendingGrid",pendingGrid?.let(::compactGrid) ?: JSONObject.NULL)
            .put("event",event).put("relatedPrecommitSha256",precommitSha ?: JSONObject.NULL)
            .put("workerScientificDecision",scientificDecision ?: JSONObject.NULL)
            .put("cursorDisposition",cursorDisposition ?: JSONObject.NULL)
            .put("workerCandidateCountBeforeHistory",candidateCount ?: JSONObject.NULL)
            .put("savedAfterHistoryCount",dedupCount ?: JSONObject.NULL)
            .put("catalogAlertEligibleAfterHistoryCount",catalogAlertEligibleCount ?: JSONObject.NULL)
            .put("notificationDelivery","NOT_ASSERTED")
            .put("preflight",preflight ?: JSONObject.NULL).put("diagnosticType",diagnosticType ?: JSONObject.NULL)
            .put("coverageClaim","PARTIAL_WORKER_RECEIPT_NOT_COMPLETE_CALIBRATION_ENDPOINT")
            .put("calibrationEndpointStatus","UNRESOLVED_NOT_FULL_WORKER")
            .put("nullAdjudication","NOT_PERFORMED").put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("fppStatus","UNAVAILABLE_NOT_ESTIMATED").put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
    }
}
