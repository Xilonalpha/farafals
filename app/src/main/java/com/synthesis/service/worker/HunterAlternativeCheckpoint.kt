package com.synthesis.service.worker

import com.synthesis.engine.xilon.AstropyBls
import com.synthesis.engine.xilon.RawFitsCadence
import com.synthesis.engine.xilon.HunterGateWindowMeasurement
import com.synthesis.engine.xilon.SectorCheck
import java.security.MessageDigest
import java.nio.ByteBuffer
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
        identity = discoveryRankPlanIdentity(gridIdentity,pass,reason,this.periods.asSequence().map{it.toRawBits()})
        directory = File(root, "alternatives-$identity")
    }

    class SliceExpired : Exception()

    data class SealedScope(val journalIdentity: String, val discoveryPlanIdentity: String,
                           val validationIdentity: String, val lane: String,
                           val orderedPeriodBitsSha256: String)

    data class Progress(val outcomes: List<JSONObject>, val required: Int,
                        val sealedScope: SealedScope? = null,
                        val researchAReceipts:List<JSONObject?>?=null) {
        val complete get() = outcomes.size == required

        /** Only the explicitly A-selected rank roster. Neither missing/unavailable
         * outputs nor an empty roster count as a calibrated family maximum. */
        fun discoveryScoreEvidence(): JSONObject {
            val scope = sealedScope
            val scores = outcomes.mapNotNull { it.optJSONObject("discoveryScore") }
            val finite = scores.filter { it.optString("scoreStatus") == "FINITE_UNCENSORED_SCORE" &&
                rankNumber(it,"rawScore") != null }
            val unavailable = scores.count { it.optString("scoreStatus") == "SCORE_UNAVAILABLE" }
            val zeroWithoutBox = finite.count { rankNumber(it,"rawScore") == 0.0 &&
                it.optString("boxStatus") == "NO_ESTIMABLE_BOX_WITH_MEASURED_SCORE" }
            val byWeight = finite.groupBy { it.optString("weightingMode") }.map { (weight, values) ->
                JSONObject().put("weightingMode",weight).put("finiteScoredRanks",values.size)
                    .put("observedMaximumRawScore",values.mapNotNull { rankNumber(it,"rawScore") }.maxOrNull() ?: JSONObject.NULL)
            }
            return JSONObject().put("scope","SELECTED_A_RANKS_ONLY_NOT_FULL_SEARCH_FAMILY")
                .put("lane",scope?.lane ?: JSONObject.NULL)
                .put("rankJournalIdentitySha256",scope?.journalIdentity ?: JSONObject.NULL)
                .put("discoveryRankPlanIdentitySha256",scope?.discoveryPlanIdentity ?: JSONObject.NULL)
                .put("validationSeriesIdentitySha256",scope?.validationIdentity ?: JSONObject.NULL)
                .put("orderedRequestedPeriodBitsSha256",scope?.orderedPeriodBitsSha256 ?: JSONObject.NULL)
                .put("requestedRanks",required).put("returnedRanks",outcomes.size)
                .put("retainedASealsInReturnedRanks",scores.size).put("finiteRawScoreRanks",finite.size)
                .put("unavailableRawScoreRanks",unavailable)
                .put("measuredZeroWithoutBoxRanks",zeroWithoutBox)
                .put("noEstimableWindowZeroConventionRanks",scores.count {
                    it.optString("engineStatus")=="EXECUTED_NO_ESTIMABLE_WINDOW_ZERO_CONVENTION"
                })
                .put("nonrepresentableWindowScoreUnavailableRanks",scores.count {
                    it.optString("engineStatus")=="EXECUTED_NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE"
                })
                .put("status",when {
                    scope == null -> "LEGACY_NO_A_SEAL_SCORE_EVIDENCE"
                    required == 0 -> "EMPTY_SELECTED_RANK_ROSTER"
                    !complete -> "SELECTED_RANK_REVIEW_INCOMPLETE"
                    scores.size != required || finite.size != required -> "SELECTED_RANK_SCORES_UNAVAILABLE_OR_PARTIAL"
                    else -> "ALL_SELECTED_RANK_RAW_SCORES_RETAINED"
                })
                .put("observedWeightingLaneMaxima",org.json.JSONArray(byWeight))
                .put("completeSearchFamilyMaximum",JSONObject.NULL).put("calibrationEligible",false)
        }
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

    /**
     * Experimental V3: independently seal the exact A-only rank before any B
     * evaluation. The old V2 journal never supplies an A score. The B identity
     * binds its exact residual series; a changed A/B input or ordered shortlist
     * uses a different journal. Score families remain separate, not a FAP.
     */
    @Throws(IOException::class)
    fun resumeSealed(
        validationIdentity: String, lane: String,
        checkActive: () -> Unit, sliceExpired: () -> Boolean,
        nominateA: (Double) -> JSONObject,
        evaluateB: (JSONObject) -> JSONObject?,
    ): Progress = resumeSealedWithResearch(validationIdentity,lane,checkActive,sliceExpired,nominateA,evaluateB,null)

    @Throws(IOException::class)
    fun resumeSealedWithResearch(
        validationIdentity: String, lane: String,
        checkActive: () -> Unit, sliceExpired: () -> Boolean,
        nominateA: (Double) -> JSONObject,
        evaluateB: (JSONObject) -> JSONObject?,
        nominateResearchA: ((Double) -> Pair<JSONObject,()->JSONObject?>)?,
    ): Progress {
        require(nominateResearchA==null || lane=="ASTROPY_FIXED_LOGLIKELIHOOD_V1")
        require(validationIdentity.matches(Regex("[0-9a-f]{64}")))
        require(lane in setOf("KOTLIN_FIXED_SIGNAL_RESIDUE_V1", "ASTROPY_FIXED_LOGLIKELIHOOD_V1"))
        val v3 = sealedRankJournalIdentity(identity,validationIdentity,lane)
        val root = File(directory.parentFile, "alternatives-v3-$v3")
        val results = ArrayList<JSONObject>()
        val researchReceipts=ArrayList<JSONObject?>()
        for ((rank, period) in periods.withIndex()) {
            checkActive()
            // New opt-in research nominations publish one directory atomically.
            // Legacy A/B files and their serialized payloads remain unchanged.
            // A staged file is never a committed rank. After process death an
            // unfinished attempt stays isolated and cannot supply a B receipt.
            val noFollow = java.nio.file.LinkOption.NOFOLLOW_LINKS
            val bundle = File(root,"$rank-native-pair-v1")
            val paired = !Files.notExists(bundle.toPath(),noFollow)
            val legacyA = File(root,"$rank-A.json")
            val legacyExtra = File(root,"$rank-research-a.json")
            if (paired && (!Files.isDirectory(bundle.toPath(),noFollow) ||
                    !Files.notExists(legacyA.toPath(),noFollow) ||
                    !Files.notExists(legacyExtra.toPath(),noFollow)))
                throw IOException("AMBIGUOUS_NATIVE_PAIR")
            val source = if (paired) bundle else root
            var a = recoverSealed(source,v3,rank,period,"A") { validARank(it,lane,period) }
            var researchReceipt:JSONObject?=null
            if (a == null) {
                if (paired || !Files.notExists(legacyExtra.toPath(),noFollow) ||
                    (nominateResearchA!=null && (!Files.notExists(legacyA.toPath(),noFollow) ||
                        !Files.notExists(File(root,"$rank-B.json").toPath(),noFollow))))
                    throw IOException("ORIGINAL_RESEARCH_SEAL_MISSING_OR_CORRUPT")
                if (sliceExpired()) break
                val captured = try {
                    nominateResearchA?.invoke(period) ?: (nominateA(period) to null)
                } catch (_: SliceExpired) { break }
                val nomination = captured.first
                checkActive()
                require(validARank(nomination,lane,period)) { "Invalid discovery rank receipt" }
                val measure = captured.second
                if (measure==null) {
                    a = commitSealed(root,v3,rank,period,"A",nomination) { validARank(it,lane,period) }
                } else {
                    // One admitted rank is one write transaction. Cancellation is
                    // still checked. Yield at the next boundary before evaluating B.
                    Files.createDirectories(root.toPath())
                    val stage = Files.createTempDirectory(root.toPath(),".pending-$rank-").toFile()
                    val original = commitSealed(stage,v3,rank,period,"A",nomination) { validARank(it,lane,period) }
                    checkActive()
                    val evidence = measure() ?: throw IOException("MISSING_NATIVE_COMPANION")
                    val receipt = writeResearchA(stage,v3,rank,period,original.sha,evidence)
                        ?: throw IOException("NATIVE_COMPANION_WRITE_FAILED")
                    checkActive()
                    if (!Files.notExists(bundle.toPath(),noFollow)) throw IOException("NATIVE_PAIR_CONFLICT")
                    Files.move(stage.toPath(),bundle.toPath(),StandardCopyOption.ATOMIC_MOVE)
                    a = recoverSealed(bundle,v3,rank,period,"A") { validARank(it,lane,period) }
                        ?.takeIf { it.sha==original.sha } ?: throw IOException("NATIVE_PAIR_READBACK")
                    researchReceipt = readResearchA(bundle,v3,rank,period,a.sha)
                        ?.takeIf { it.getString("sha256")==receipt.getString("sha256") }
                        ?.put("receiptRecovery","CREATED_THIS_INVOCATION")
                        ?: throw IOException("NATIVE_PAIR_RECEIPT_READBACK")
                }
            } else if (paired || nominateResearchA!=null) {
                // A historical seal without its original evidence is not repairable
                // by rerunning JNI. Reject it before the B callback can run.
                val recovered=readResearchA(source,v3,rank,period,a.sha)
                    ?: throw IOException("ORIGINAL_NATIVE_INVOCATION_NOT_RETAINED")
                if (nominateResearchA!=null)
                    researchReceipt=recovered.put("receiptRecovery","RECOVERED_PRIOR_INVOCATION")
            }
            val sealed = checkNotNull(a)
            fun validB(row: JSONObject): Boolean {
                if (row.optString("aSealSha256") != sealed.sha ||
                    row.optString("rankJournalIdentitySha256") != v3 ||
                    row.optString("aSealPayload") != sealed.payload ||
                    rankCount(row,"rank") != rank + 1 ||
                    rankNumber(row,"trialPeriodDays")?.toRawBits() != period.toRawBits() ||
                    !sameARank(row.optJSONObject("discoveryScore"), sealed.row)) return false
                val hasBox = sealed.row.optJSONObject("geometry") != null
                return when (row.optString("outcome")) {
                    "BOX_TESTED" -> hasBox && row.optJSONObject("box") != null &&
                        row.optString("holdoutEvaluation") == "RETURNED_FIXED_A_BOX" &&
                        sameGeometry(row.getJSONObject("box"), sealed.row.getJSONObject("geometry"), lane) &&
                        validFixedBResult(row.getJSONObject("box"), lane)
                    "NO_ESTIMABLE_BOX" -> !row.has("box") && !hasBox &&
                        row.optString("holdoutEvaluation") == "NOT_RUN_NO_ESTIMABLE_A_BOX"
                    else -> false
                }
            }
            var b = recoverSealed(root, v3, rank, period, "B", ::validB)
            if (b == null) {
                if (sliceExpired()) break
                val geometry = sealed.row.optJSONObject("geometry")
                val box = if (geometry != null) {
                    // A is committed and read back before this callback can see B.
                    try { evaluateB(JSONObject(geometry.toString())) }
                    catch (_: SliceExpired) { break }
                } else null
                checkActive()
                // A nominated geometry cannot be silently converted into a no-box
                // result by a missing B callback. Leave the rank unresolved.
                if (geometry != null && box == null) throw IOException("Fixed-A holdout receipt unavailable")
                val row = JSONObject().put("rank", rank + 1).put("trialPeriodDays", period)
                    .put("outcome", if (box == null) "NO_ESTIMABLE_BOX" else "BOX_TESTED")
                    .put("holdoutEvaluation", if (box == null) "NOT_RUN_NO_ESTIMABLE_A_BOX" else "RETURNED_FIXED_A_BOX")
                    .put("rankJournalIdentitySha256", v3)
                    .put("aSealSha256", sealed.sha).put("aSealPayload", sealed.payload)
                    .put("discoveryScore", sealed.row)
                if (box != null) row.put("box", box)
                require(validB(row)) { "Holdout changed sealed discovery geometry" }
                b = commitSealed(root, v3, rank, period, "B", row, validate=::validB)
            }
            results += checkNotNull(b).row
            researchReceipts += researchReceipt
        }
        val periodBitsSha = HunterResumableTransport.sha(
            periods.joinToString("\n") { it.toRawBits().toString() }.toByteArray(Charsets.UTF_8))
        return Progress(results, periods.size,
            SealedScope(v3, identity, validationIdentity, lane, periodBitsSha),
            if(nominateResearchA!=null)researchReceipts else null)
    }

    private data class SealedRecord(val row: JSONObject, val sha: String, val payload: String)

    private fun recoverSealed(root: File, id: String, rank: Int, period: Double, stage: String,
                              validate: (JSONObject) -> Boolean): SealedRecord? {
        val file = File(root, "$rank-$stage.json")
        if (!Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) ||
            file.length() !in 66L..16384L) return null
        return try {
            val stored = file.readText(Charsets.UTF_8)
            val newline = stored.indexOf('\n')
            if (newline != 64) return null
            val payload = stored.substring(newline + 1)
            val sha = HunterResumableTransport.sha(payload.toByteArray(Charsets.UTF_8))
            if (stored.substring(0, newline) != sha) return null
            val wrapper = JSONObject(payload)
            if (wrapper.optString("revision") != "HUNTER_A_SEALED_REVIEW_V3" ||
                wrapper.optString("identity") != id || wrapper.optString("stage") != stage ||
                rankCount(wrapper,"rank") != rank + 1 ||
                wrapper.opt("periodBits") != period.toRawBits().toString()) return null
            val row = wrapper.getJSONObject("row")
            if (!validate(row)) return null
            SealedRecord(row, sha, payload)
        } catch (_: org.json.JSONException) { null }
    }

    private fun commitSealed(root: File, id: String, rank: Int, period: Double, stage: String,
                             row: JSONObject, validate: (JSONObject) -> Boolean): SealedRecord {
        Files.createDirectories(root.toPath())
        val dest = root.toPath().resolve("$rank-$stage.json")
        val payload = JSONObject().put("revision", "HUNTER_A_SEALED_REVIEW_V3")
            .put("identity", id).put("stage", stage).put("rank", rank + 1)
            .put("periodBits", period.toRawBits().toString()).put("row", row)
            .toString().toByteArray(Charsets.UTF_8)
        val hash = HunterResumableTransport.sha(payload)
        val envelope = (hash + "\n").toByteArray(Charsets.UTF_8) + payload
        if (envelope.size > 16384) throw IOException("Sealed rank receipt representation")
        val temp = Files.createTempFile(root.toPath(), "$rank-$stage-", ".part")
        try {
            FileOutputStream(temp.toFile()).use { it.write(envelope); it.fd.sync() }
            // Only invalid/missing receipts are replaced; the sole survey runner
            // owns this checkpoint. Exact retries are recovered before evaluation.
            Files.move(temp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            if (!Files.readAllBytes(dest).contentEquals(envelope)) throw IOException("Sealed rank byte verification")
            val checked = recoverSealed(root, id, rank, period, stage, validate)
            if (checked == null || checked.sha != hash) throw IOException("Sealed rank readback verification")
            return checked
        } finally { Files.deleteIfExists(temp) }
    }

    // Separate immutable research envelope: no A/B bytes or envelope cap changes.
    private fun readResearchA(root:File,id:String,rank:Int,period:Double,seal:String):JSONObject? {
        val file=File(root,"$rank-research-a.json")
        return try{
            if(!Files.isRegularFile(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS) ||
                file.length() !in 66L..8192L)return null
            val stored=file.readText(Charsets.UTF_8);val n=stored.indexOf('\n')
            if(n!=64)return null
            val payload=stored.substring(65);val digest=HunterResumableTransport.sha(payload.toByteArray(Charsets.UTF_8))
            if(stored.substring(0,n)!=digest)return null
            val row=JSONObject(payload)
            if(row.optString("schema")!="HUNTER_ORIGINAL_A_RESEARCH_RECEIPT_V2")return null
            if(row.optString("journalIdentity")!=id || row.optInt("rank")!=rank+1 ||
                row.optString("periodBits")!=period.toRawBits().toString() ||row.optString("aSealSha256")!=seal ||
                row.optJSONObject("evidence")==null)return null
            JSONObject().put("sha256",digest).put("payload",payload)
        }catch(_:IOException){null}catch(_:org.json.JSONException){null}
    }
    private fun writeResearchA(root:File,id:String,rank:Int,period:Double,seal:String,evidence:JSONObject):JSONObject? {
        val payload=JSONObject().put("schema","HUNTER_ORIGINAL_A_RESEARCH_RECEIPT_V2")
            .put("journalIdentity",id).put("rank",rank+1).put("periodBits",period.toRawBits().toString())
            .put("aSealSha256",seal).put("evidence",evidence).toString().toByteArray(Charsets.UTF_8)
        val hash=HunterResumableTransport.sha(payload)
        val bytes=(hash+"\n").toByteArray(Charsets.UTF_8)+payload
        if(bytes.size>8192)return null
        val dest=File(root,"$rank-research-a.json").toPath()
        if(Files.exists(dest,java.nio.file.LinkOption.NOFOLLOW_LINKS))return null
        val tmp=Files.createTempFile(root.toPath(),"rank-$rank-research-",".part")
        try{
            FileOutputStream(tmp.toFile()).use{it.write(bytes);it.fd.sync()}
            // Single writer owns the checkpoint; do not overwrite any evidence.
            if(Files.exists(dest,java.nio.file.LinkOption.NOFOLLOW_LINKS))return null
            Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE)
            if(!Files.readAllBytes(dest).contentEquals(bytes))return null
            return readResearchA(root,id,rank,period,seal)
        }finally{Files.deleteIfExists(tmp)}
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


/** Explicit lane-separated discovery evidence. The score is raw, never one-period
 * SDE or a probability. A backend null has no justified numerical zero. */
internal fun fixedRankNomination(
    fit: com.synthesis.engine.xilon.TessFitsLightCurveEngine.BlsOutput?
): JSONObject {
    val lane = "KOTLIN_FIXED_SIGNAL_RESIDUE_V1"
    val convention = fit?.maximumSignalResidue?.takeIf { it.isFinite() && it >= 0.0 }
    val estimable = fit?.fixedTrialEstimableWindows
    val nonrepresentable = fit?.fixedTrialNonrepresentableWindows
    val raw = convention?.takeIf { estimable != null && estimable > 0 && nonrepresentable == 0 }
    val box = fit?.diagnosticBox?.let {
        JSONObject().put("periodDays", it.periodDays).put("epochBtjd", it.epochBtjd)
            .put("durationHours", it.durationHours).put("depthPpm", it.depthPpm)
    }
    return discoveryRank(lane, fit?.weightingMode ?: "UNAVAILABLE",
        when {
            nonrepresentable != null && nonrepresentable > 0 -> "EXECUTED_NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE"
            estimable == 0 -> "EXECUTED_NO_ESTIMABLE_WINDOW_ZERO_CONVENTION"
            else -> fit?.detectionStatus ?: "FIXED_SCAN_UNAVAILABLE"
        }, raw, box, estimable, nonrepresentable, convention)
}

/** Separate research status ABI evidence; never upgrades the historical V1
 * nomination or changes operational selection, fixed B or promotion. */
internal fun nativeRankStatusEvidenceV1(period:Double,measurement:AstropyBls.FixedRankStatus):JSONObject {
    val counts=measurement.counts?.let{c->JSONObject().put("opportunities",c.opportunities)
        .put("noInformation",c.noInformation).put("nonrepresentable",c.nonrepresentable)
        .put("finiteInformation",c.finiteInformation).put("brightOnly",c.brightOnly)
        .put("eligibleDip",c.eligibleDip).put("exactZeroDip",c.exactZeroDip)}
    return JSONObject().put("schema","HUNTER_ASTROPY_FIXED_RANK_STATUS_RESEARCH_V1")
        .put("scope",measurement.scope).put("lane","ASTROPY_FIXED_LOGLIKELIHOOD_V1")
        .put("periodBits",period.takeIf{it.isFinite()&&it>0}?.toRawBits()?.toString()?:JSONObject.NULL)
        .put("measurementStatus",measurement.status).put("windowCounts",counts?:JSONObject.NULL)
        .put("rawScore",measurement.rawScore?:JSONObject.NULL)
        .put("rawScoreBits",measurement.rawScore?.toRawBits()?.toString()?:JSONObject.NULL)
        .put("observedMaximum",measurement.observedMaximum?:JSONObject.NULL)
        .put("legacyBoxAvailable",measurement.legacyFit!=null)
        .put("usesHoldoutFlux",false).put("completeFamilyMaximum",JSONObject.NULL)
        .put("calibrationEligible",false).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
}

/** Companion measurement for the exact legacy sealed A rank. A separate
 * typed schema prevents a receipt from an older V3 journal counting as status
 * evidence. It does NOT supply geometry to the adaptive worker. */
internal fun nativeResearchRankSidecarV1(
    progress: HunterAlternativeCheckpoint.Progress, index: Int, abiSha256: String,
    measurement: AstropyBls.FixedRankStatus, originalRawWords: List<Long>?
): JSONObject {
    require(progress.complete && index in progress.outcomes.indices &&
        abiSha256.matches(Regex("[0-9a-f]{64}")))
    val scope=checkNotNull(progress.sealedScope)
    require(scope.lane=="ASTROPY_FIXED_LOGLIKELIHOOD_V1")
    require(scope.journalIdentity==sealedRankJournalIdentity(scope.discoveryPlanIdentity,scope.validationIdentity,scope.lane))
    val outcome=progress.outcomes[index]
    val period=outcome.getDouble("trialPeriodDays")
    require(period.isFinite() && period>0.0 && outcome.getInt("rank")==index+1)
    val seal=outcome.getString("aSealSha256")
    val payload=outcome.getString("aSealPayload")
    require(seal==HunterResumableTransport.sha(payload.toByteArray(Charsets.UTF_8)))
    val wrapper=JSONObject(payload)
    val a=wrapper.getJSONObject("row")
    require(wrapper.optString("revision")=="HUNTER_A_SEALED_REVIEW_V3" &&
        wrapper.optString("identity")==scope.journalIdentity && wrapper.optString("stage")=="A" &&
        wrapper.optInt("rank")==index+1 && wrapper.optString("periodBits")==period.toRawBits().toString() &&
        outcome.optString("rankJournalIdentitySha256")==scope.journalIdentity &&
        validSealedDiscoveryRank(a,scope.lane,period) && sameARank(outcome.optJSONObject("discoveryScore"),a))
    val legacyParity=originalRawWords!=null && originalRawWords.size==7 &&
        originalRawWords==measurement.legacyRawWords &&
        sameARank(nativeRankNomination(measurement.legacyFit),a)
    val measurementEvidence=nativeRankStatusEvidenceV1(period,measurement)
    val counts=measurement.counts
    val score=measurement.rawScore
    val validPartition=counts!=null && counts.opportunities in 1L..25L*(2561L+10L+1L) &&
        listOf(counts.noInformation,counts.nonrepresentable,counts.finiteInformation,counts.brightOnly,
            counts.eligibleDip,counts.exactZeroDip).all{it in 0L..counts.opportunities} &&
        counts.noInformation+counts.nonrepresentable+counts.finiteInformation==counts.opportunities &&
        counts.brightOnly+counts.eligibleDip==counts.finiteInformation && counts.exactZeroDip<=counts.eligibleDip
    val finite=legacyParity && validPartition && counts!=null && counts.nonrepresentable==0L &&
        score!=null && score.isFinite() && score.toRawBits()==measurement.observedMaximum?.toRawBits() &&
        originalRawWords?.get(0)==score.toRawBits() && originalRawWords?.get(6)==score.toRawBits() &&
        ((measurement.status=="MEASURED_FINITE_POSITIVE" && score>0.0 &&
            counts.eligibleDip>0L && measurement.legacyFit!=null) ||
         (measurement.status=="MEASURED_FINITE_ZERO" && score==0.0 && counts.exactZeroDip>0L))
    val outerStatus=when {
        !legacyParity -> "LEGACY_PARITY_UNAVAILABLE_OR_MISMATCH"
        measurement.status in setOf("MEASURED_FINITE_POSITIVE","MEASURED_FINITE_ZERO") && !finite ->
            "MEASURED_STATUS_INCONSISTENT"
        measurement.status=="NO_ESTIMABLE_WINDOW" &&
            (!validPartition || counts==null || counts.finiteInformation!=0L || counts.nonrepresentable!=0L || score!=null) ->
            "STRUCTURAL_STATUS_INCONSISTENT"
        measurement.status=="NO_DIP_ELIGIBLE_WINDOW" &&
            (!validPartition || counts==null || counts.finiteInformation<=0L || counts.eligibleDip!=0L ||
                counts.nonrepresentable!=0L || score!=null) -> "STRUCTURAL_STATUS_INCONSISTENT"
        else -> measurement.status
    }
    return JSONObject().put("schema","HUNTER_NATIVE_RANK_STATUS_RESEARCH_V1")
        .put("scope",measurement.scope).put("lane",scope.lane).put("abiSha256",abiSha256)
        .put("rankJournalIdentitySha256",scope.journalIdentity)
        .put("discoveryRankPlanIdentitySha256",scope.discoveryPlanIdentity)
        .put("validationSeriesIdentitySha256",scope.validationIdentity)
        .put("orderedRequestedPeriodBitsSha256",scope.orderedPeriodBitsSha256)
        .put("rank",index+1).put("trialPeriodBits",period.toRawBits().toString())
        .put("aSealSha256",seal).put("aSealPayload",payload)
        .put("legacyParity",legacyParity)
        .put("status",outerStatus)
        .put("rawScoreBits",measurement.rawScore?.toRawBits()?.toString()?.takeIf{finite}?:JSONObject.NULL)
        .put("observedMaximumBits",measurement.observedMaximum?.toRawBits()?.toString()?:JSONObject.NULL)
        .put("legacyRawWords",measurement.legacyRawWords?.let{org.json.JSONArray(it.map(Long::toString))}?:JSONObject.NULL)
        .put("originalRawWords",originalRawWords?.let{org.json.JSONArray(it.map(Long::toString))}?:JSONObject.NULL)
        .put("measurement",measurementEvidence).put("scopeNotWholeFamily",true)
}

/** Research V2 wraps the actual original legacy invocation, with a separate
 * typed source-equivalent companion measured after committing A and before B. The companion
 * is not a claim that the legacy ABI itself emitted opportunity counters. */
internal fun nativeAInvocationEvidenceV2(period:Double, abi:String, inputSha:String,
        original:List<Long>?, typed:AstropyBls.FixedRankStatus):JSONObject {
    fun words(v:List<Long>?) = v?.let{org.json.JSONArray(it.map(Long::toString))} ?: JSONObject.NULL
    fun bits(v:Double?) = v?.toRawBits()?.toString() ?: JSONObject.NULL
    val fit=typed.legacyFit?.let{listOf(it.period,it.epoch,it.depth,it.error,it.durationDays,it.likelihood,it.snr).map(Double::toRawBits)}
    val c=typed.counts?.let{org.json.JSONArray(listOf(it.opportunities,it.noInformation,it.nonrepresentable,
        it.finiteInformation,it.brightOnly,it.eligibleDip,it.exactZeroDip))}
    return JSONObject().put("schema","HUNTER_NATIVE_A_INVOCATION_RESEARCH_V2")
        .put("abiSha256",abi).put("preparedInputSha256",inputSha).put("periodBits",period.toRawBits().toString())
        .put("originalWordsOrigin","ACTUAL_LEGACY_NOMINATION_POWER_RETURN")
        .put("originalRawWords",words(original))
        .put("typedWordsOrigin","SEPARATE_SOURCE_EQUIVALENT_COMPANION_AFTER_A_SEAL_BEFORE_B_NOT_ORIGINAL_CALL")
        .put("typedStatus",typed.status).put("typedCounts",c?:JSONObject.NULL)
        .put("typedRawScoreBits",bits(typed.rawScore)).put("typedObservedMaximumBits",bits(typed.observedMaximum))
        .put("typedLegacyFitBits",words(fit)).put("typedLegacyRawWords",words(typed.legacyRawWords))
}
internal fun nativeSidecarFromOriginalSealV2(progress:HunterAlternativeCheckpoint.Progress,index:Int,
        abi:String,inputSha:String):JSONObject {
    val outcome=progress.outcomes[index]
    val receipt=progress.researchAReceipts?.getOrNull(index) ?: throw IOException("ORIGINAL_NATIVE_INVOCATION_NOT_RETAINED")
    val payload=receipt.getString("payload")
    val hash=receipt.getString("sha256")
    require(hash==HunterResumableTransport.sha(payload.toByteArray(Charsets.UTF_8)))
    val wrapper=JSONObject(payload)
    require(wrapper.optString("schema")=="HUNTER_ORIGINAL_A_RESEARCH_RECEIPT_V2" &&
        wrapper.getString("journalIdentity")==progress.sealedScope?.journalIdentity &&
        wrapper.getInt("rank")==index+1 && wrapper.getString("periodBits")==outcome.getDouble("trialPeriodDays").toRawBits().toString() &&
        wrapper.getString("aSealSha256")==outcome.getString("aSealSha256"))
    val row=wrapper.getJSONObject("evidence")
    val keys=setOf("schema","abiSha256","preparedInputSha256","periodBits","originalWordsOrigin","originalRawWords",
        "typedWordsOrigin","typedStatus","typedCounts","typedRawScoreBits","typedObservedMaximumBits","typedLegacyFitBits","typedLegacyRawWords")
    require(row.keys().asSequence().toSet()==keys && row.getString("schema")=="HUNTER_NATIVE_A_INVOCATION_RESEARCH_V2" &&
        row.getString("abiSha256")==abi && row.getString("preparedInputSha256")==inputSha &&
        row.getString("periodBits")==outcome.getDouble("trialPeriodDays").toRawBits().toString() &&
        row.getString("originalWordsOrigin")=="ACTUAL_LEGACY_NOMINATION_POWER_RETURN" &&
        row.getString("typedWordsOrigin")=="SEPARATE_SOURCE_EQUIVALENT_COMPANION_AFTER_A_SEAL_BEFORE_B_NOT_ORIGINAL_CALL")
    fun readWords(key:String):List<Long>? {
        if(row.isNull(key))return null
        val arr=row.getJSONArray(key)
        require(arr.length()==7)
        return List(7){i-> arr.getString(i).let{v->v.toLong().also{require(it.toString()==v)}}}
    }
    fun readBits(key:String):Double? {
        if(row.isNull(key))return null
        val str=row.getString(key);val raw=str.toLong()
        require(raw.toString()==str)
        return Double.fromBits(raw).also{require(it.isFinite())}
    }
    val rawFit=readWords("typedLegacyFitBits")?.map{Double.fromBits(it)}
    val fit=rawFit?.let{require(it.all{v->v.isFinite()});AstropyBls.Fit(it[0],it[1],it[2],it[3],it[4],it[5],it[6])}
    val counts=row.optJSONArray("typedCounts")?.let{a->
        require(a.length()==7)
        val n=List(7){i->(a.get(i) as Number).toLong().also{v->require(v>=0L && v.toDouble()==a.getDouble(i))}}
        AstropyBls.StatusCounts(n[0],n[1],n[2],n[3],n[4],n[5],n[6])}
    val typed=AstropyBls.FixedRankStatus(row.getString("typedStatus"),counts,readBits("typedRawScoreBits"),
        readBits("typedObservedMaximumBits"),fit,readWords("typedLegacyRawWords"))
    val original=readWords("originalRawWords")
    return nativeResearchRankSidecarV1(progress,index,abi,typed,original)
        .put("schema","HUNTER_NATIVE_RANK_STATUS_RESEARCH_V2")
        .put("preparedInputSha256",inputSha).put("originalWordsOrigin",row.getString("originalWordsOrigin"))
        .put("typedWordsOrigin",row.getString("typedWordsOrigin"))
        .put("originalResearchReceiptSha256",hash).put("originalResearchReceiptPayload",payload)
}

internal fun nativeRankNomination(fit: AstropyBls.Fit?): JSONObject {
    val lane = "ASTROPY_FIXED_LOGLIKELIHOOD_V1"
    val geometry = fit?.let {
        JSONObject().put("periodDays", it.period).put("epochBtjd", it.epoch)
            .put("durationHours", it.durationDays * 24).put("relativeDepth", it.depth)
            .put("conditionalDepthError", it.error).put("logLikelihood", it.likelihood)
            .put("conditionalSnr", it.snr)
    }
    return discoveryRank(lane, "WEIGHTED_FLUX_ERR",
        if (fit == null) "BACKEND_RESULT_UNAVAILABLE" else "BACKEND_RESULT_RETURNED",
        fit?.likelihood?.takeIf { it.isFinite() }, geometry,
        null, null, fit?.likelihood?.takeIf { it.isFinite() })
}

private fun discoveryRank(lane: String, weighting: String, status: String,
                          score: Double?, geometry: JSONObject?,
                          estimableWindows: Int?, nonrepresentableWindows: Int?,
                          engineRawScore: Double?): JSONObject =
    JSONObject().put("schema", "HUNTER_DISCOVERY_RANK_SCORE_V1").put("lane", lane)
        .put("weightingMode", weighting).put("engineStatus", status)
        .put("scoreStatus", if (score == null) "SCORE_UNAVAILABLE" else "FINITE_UNCENSORED_SCORE")
        .put("rawScore", score ?: JSONObject.NULL)
        .put("rawScoreBits", score?.toRawBits()?.toString() ?: JSONObject.NULL)
        .put("estimableTemplateWindows",estimableWindows ?: JSONObject.NULL)
        .put("nonrepresentableTemplateWindows",nonrepresentableWindows ?: JSONObject.NULL)
        .put("engineRawScoreConvention",engineRawScore ?: JSONObject.NULL)
        .put("boxStatus", if (geometry != null) "ESTIMABLE_A_BOX"
            else if (score != null) "NO_ESTIMABLE_BOX_WITH_MEASURED_SCORE" else "NO_ESTIMABLE_BOX_SCORE_UNAVAILABLE")
        .put("geometry", geometry ?: JSONObject.NULL)
        .put("usesHoldoutFlux", false)

private fun rankNumber(o: JSONObject, k: String): Double? =
    (o.opt(k) as? Number)?.toDouble()?.takeIf { it.isFinite() }

private fun geometryKeys(lane: String): List<String> =
    if (lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1")
        listOf("periodDays", "epochBtjd", "durationHours", "depthPpm")
    else listOf("periodDays", "epochBtjd", "durationHours", "relativeDepth",
        "conditionalDepthError", "logLikelihood", "conditionalSnr")

/** Exact existing V2 rank-plan preimage, now streamed for reuse by the
 * receipt verifier. The byte format and V3 journal identity are unchanged. */
internal fun discoveryRankPlanIdentity(gridIdentity:String,pass:Int,reason:String,
    orderedPeriodBits:Sequence<Long>):String {
    require(gridIdentity.isNotBlank()&&pass>0&&reason.matches(Regex("[A-Z_]+")))
    val md=java.security.MessageDigest.getInstance("SHA-256")
    fun append(text:String){md.update(text.toByteArray(Charsets.UTF_8))}
    append("HUNTER_SHADOW_REVIEW_V2\n")
    append("${gridIdentity.length}:$gridIdentity\n$pass\n$reason\n")
    orderedPeriodBits.forEach { append("$it\n") }
    return md.digest().joinToString(""){"%02x".format(it)}
}

internal fun sealedRankJournalIdentity(planIdentity:String,validationIdentity:String,lane:String):String =
    HunterResumableTransport.sha(
        "HUNTER_A_SEALED_REVIEW_V3\n$planIdentity\n$validationIdentity\n$lane".toByteArray(Charsets.UTF_8))

/** Reuse the exact writer's sealed nomination validation, not a second
 * weaker receipt-specific scientific or numeric rule. */
internal fun validSealedDiscoveryRank(row:JSONObject,lane:String,period:Double):Boolean =
    validARank(row,lane,period)

private fun validARank(row: JSONObject, lane: String, period: Double): Boolean {
    val fields=setOf("schema","lane","weightingMode","engineStatus","scoreStatus","rawScore",
        "rawScoreBits","estimableTemplateWindows","nonrepresentableTemplateWindows","engineRawScoreConvention","boxStatus","geometry","usesHoldoutFlux")
    if (row.keys().asSequence().toSet()!=fields ||
        row.opt("schema") != "HUNTER_DISCOVERY_RANK_SCORE_V1" ||
        row.opt("lane") != lane || row.opt("usesHoldoutFlux") != false ||
        (row.opt("engineStatus") as? String).isNullOrBlank()) return false
    val weighting = row.optString("weightingMode")
    if (lane == "ASTROPY_FIXED_LOGLIKELIHOOD_V1" && weighting != "WEIGHTED_FLUX_ERR") return false
    if (lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1" &&
        weighting !in setOf("WEIGHTED_FLUX_ERR","UNWEIGHTED_NO_FLUX_ERR","INVALID","UNAVAILABLE")) return false
    val score = rankNumber(row, "rawScore")
    if (score == null) {
        if (!row.has("rawScore") || !row.isNull("rawScore") ||
            !row.has("rawScoreBits") || !row.isNull("rawScoreBits") ||
            row.optString("scoreStatus") != "SCORE_UNAVAILABLE") return false
    } else if (row.optString("scoreStatus") != "FINITE_UNCENSORED_SCORE" ||
        row.optString("rawScoreBits") != score.toRawBits().toString() ||
        lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1" && (score < 0 ||
            weighting !in setOf("WEIGHTED_FLUX_ERR","UNWEIGHTED_NO_FLUX_ERR"))) return false
    val engineStatus = row.optString("engineStatus")
    val convention = rankNumber(row,"engineRawScoreConvention")
    val estimable = rankCount(row,"estimableTemplateWindows")
    val nonrepresentable = rankCount(row,"nonrepresentableTemplateWindows")
    val nonrepresentableRank = lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1" && nonrepresentable != null && nonrepresentable > 0
    if (lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1") {
        if (nonrepresentableRank) {
            if (score != null || convention == null || estimable == null ||
                engineStatus != "EXECUTED_NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE") return false
        } else if (estimable == 0) {
            if (nonrepresentable != 0 || score != null || convention != 0.0 ||
                engineStatus != "EXECUTED_NO_ESTIMABLE_WINDOW_ZERO_CONVENTION") return false
        } else if (estimable != null) {
            if (nonrepresentable != 0 || score == null || convention?.toRawBits()!=score.toRawBits() ||
                engineStatus != "NO_SIGNIFICANT_TRANSIT") return false
        } else if (score != null || !row.isNull("engineRawScoreConvention") ||
            !row.isNull("estimableTemplateWindows") || !row.isNull("nonrepresentableTemplateWindows") ||
            engineStatus !in setOf("FIXED_SCAN_UNAVAILABLE","NO_SIGNIFICANT_TRANSIT",
                "INVALID_CADENCES","INVALID_NOISE_WEIGHTS","INVALID_NUMERIC_RANGE")) return false
    } else if (!row.isNull("estimableTemplateWindows") || !row.isNull("nonrepresentableTemplateWindows") ||
        (if(score==null) !row.isNull("engineRawScoreConvention") else convention?.toRawBits()!=score.toRawBits()) ||
        engineStatus != (if (score == null) "BACKEND_RESULT_UNAVAILABLE" else "BACKEND_RESULT_RETURNED")) return false
    val geometry = row.optJSONObject("geometry")
    if (geometry == null) return row.has("geometry") && row.isNull("geometry") &&
        (score == null || lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1" && score == 0.0) &&
        row.optString("boxStatus") == (if (score == null) "NO_ESTIMABLE_BOX_SCORE_UNAVAILABLE"
        else "NO_ESTIMABLE_BOX_WITH_MEASURED_SCORE")
    val keys = geometryKeys(lane)
    if ((score == null && !nonrepresentableRank) || row.optString("boxStatus") != "ESTIMABLE_A_BOX" ||
        geometry.length() != keys.size || keys.any { rankNumber(geometry, it) == null } ||
        rankNumber(geometry, "periodDays")?.toRawBits() != period.toRawBits() ||
        geometry.getDouble("durationHours") <= 0.0) return false
    return if(lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1")
        geometry.getDouble("depthPpm") > 0.0 && (score ?: convention ?: 0.0) > 0.0
    else geometry.getDouble("relativeDepth") > 0.0 && geometry.getDouble("conditionalDepthError") > 0.0 &&
        geometry.getDouble("logLikelihood").toRawBits() == score?.toRawBits()
}

private fun sameGeometry(result: JSONObject, a: JSONObject, lane: String): Boolean =
    geometryKeys(lane).all { key ->
        val rk = if (lane == "KOTLIN_FIXED_SIGNAL_RESIDUE_V1" && key == "periodDays") "trialPeriodDays" else key
        rankNumber(result, rk)?.toRawBits() == rankNumber(a,key)?.toRawBits() && rankNumber(a,key) != null
    }

private fun sameARank(embedded: JSONObject?, sealed: JSONObject): Boolean {
    if (embedded == null || embedded.length() != sealed.length()) return false
    return sealed.keys().asSequence().all { key ->
        if (!embedded.has(key)) return@all false
        if (key == "geometry") {
            val x = sealed.optJSONObject(key); val y = embedded.optJSONObject(key)
            if (x == null) y == null && embedded.has(key) && embedded.isNull(key)
            else y != null && x.length() == y.length() && x.keys().asSequence().all { k ->
                rankNumber(x,k)?.toRawBits() == rankNumber(y,k)?.toRawBits() && rankNumber(x,k) != null
            }
        } else if(key == "rawScore" || key == "engineRawScoreConvention") {
            val x = rankNumber(sealed,key); val y = rankNumber(embedded,key)
            if(x == null) embedded.has(key) && embedded.isNull(key) else x.toRawBits() == y?.toRawBits()
        } else sealed.opt(key) == embedded.opt(key)
    }
}


/** Conserve the actual three frozen phase controls; no additional B search. */
internal fun fixedRankHoldoutControls(check: com.synthesis.engine.xilon.SectorCheck): org.json.JSONArray =
    org.json.JSONArray(check.controls.map { ctl ->
        JSONObject().put("percent",ctl.percent).put("covered",ctl.covered).put("hits",ctl.hits)
    })

private fun rankCount(o: JSONObject, k: String): Int? =
    rankNumber(o,k)?.takeIf { it >= 0.0 && it <= Int.MAX_VALUE && it == it.toInt().toDouble() }?.toInt()

private fun validFixedBResult(b: JSONObject, lane: String): Boolean {
    val native = lane == "ASTROPY_FIXED_LOGLIKELIHOOD_V1"
    val covered = rankCount(b, if(native) "coveredB" else "holdoutCovered") ?: return false
    val supported = rankCount(b, if(native) "supportedB" else "holdoutSupported") ?: return false
    val control = rankCount(b, if(native) "controlB" else "holdoutControlHits") ?: return false
    if (supported > covered || b.opt("A_morphologyPass") !is Boolean ||
        b.opt("B_morphologyPass") !is Boolean) return false
    if(b.has("morphologyResearchEvidence")) {
        val evidence=b.optJSONArray("morphologyResearchEvidence")?:return false
        if(evidence.length()!=2)return false
        for(i in 0..1) {
            val item=evidence.optJSONObject(i)?:return false
            val side=if(i==0)"A" else "B"
            if(item.optString("route")!="RANK_$side"||
                !item.optString("inputSeriesSha256").matches(Regex("[0-9a-f]{64}"))||
                item.opt("periodBits")!=rankNumber(b,if(native)"periodDays" else "trialPeriodDays")?.toRawBits()?.toString()||
                item.opt("epochBits")!=rankNumber(b,"epochBtjd")?.toRawBits()?.toString()||
                item.opt("durationHoursBits")!=rankNumber(b,"durationHours")?.toRawBits()?.toString()||
                item.opt("vetoPass")!=b.opt("${side}_morphologyPass")||
                !validMorphologyOperandsReceipt(item))return false
        }
    }
    val controls = b.optJSONArray("B_phaseControls") ?: return false
    if (controls.length() != 0 && controls.length() != 3) return false
    var strongest = 0
    var completeControls = controls.length() == 3
    for (i in 0 until controls.length()) {
        val ctl = controls.optJSONObject(i) ?: return false
        val n = rankCount(ctl,"covered") ?: return false
        val hits = rankCount(ctl,"hits") ?: return false
        if (rankCount(ctl,"percent") != (i+1)*25 || hits > n) return false
        strongest = maxOf(strongest,hits)
        completeControls = completeControls && n > 0
    }
    if (strongest != control ||
        b.opt(if(native) "B_controlCoverage" else "hasControlCoverage") != completeControls) return false
    if(b.has("B_gateWindowEvidence")) {
        val evidence=b.optJSONObject("B_gateWindowEvidence")?:return false
        if(evidence.optString("scope")!="ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP" ||
            evidence.optString("layout")!="BIG_ENDIAN_PERCENT32_CYCLE64_ROW32_HIT32_SEVEN_RAW_BINARY64_SUPPORT8_V1" ||
            evidence.opt("calibrationEligible")!=false || !evidence.has("completeFamilyStatistic") ||
            !evidence.isNull("completeFamilyStatistic"))return false
        val phases=evidence.optJSONArray("phases")?:return false
        if(phases.length()!=4)return false
        for(i in 0..3) {
            val p=phases.optJSONObject(i)?:return false
            if(rankCount(p,"percent")!=i*25)return false
            val ctl=if(i==0)null else controls.optJSONObject(i-1)
            val ec=if(i==0)covered else ctl?.let{rankCount(it,"covered")}
            val es=if(i==0)supported else ctl?.let{rankCount(it,"hits")}
            if(!p.has("gateCovered") || !p.has("gateSupported") ||
                (if(ec==null)!p.isNull("gateCovered") else rankCount(p,"gateCovered")!=ec) ||
                (if(es==null)!p.isNull("gateSupported") else rankCount(p,"gateSupported")!=es))return false
            when(p.optString("status")) {
                "UNAVAILABLE_NO_GATE_OPERANDS" -> if(p.has("operandsSha256")||(es?:0)>0)return false
                "ACTUAL_GATE_OPERANDS_DIGEST" -> {
                    val n=rankCount(p,"allEventsIncludingSingletons")?:return false
                    val f=rankCount(p,"finiteConditionalRatios")?:return false
                    val missing=rankCount(p,"nonrepresentableConditionalRatios")?:return false
                    if(ec==null||es==null||n<=0||ec>n||f>n||missing!=n-f||
                        !p.optString("operandsSha256").matches(Regex("[0-9a-f]{64}")))return false
                    if(!p.has("maxSignedDeficitOverConditionalScale")||!p.has("minSignedDeficitOverConditionalScale"))return false
                    if(f==0) {
                        if(!p.isNull("maxSignedDeficitOverConditionalScale")||!p.isNull("minSignedDeficitOverConditionalScale"))return false
                    } else {
                        val max=rankNumber(p,"maxSignedDeficitOverConditionalScale")?:return false
                        val min=rankNumber(p,"minSignedDeficitOverConditionalScale")?:return false
                        if(max<min)return false
                    }
                }
                else -> return false
            }
        }
    }
    return when(b.optString(if(native) "fixedBStatus" else "holdoutStatus")) {
        "INVALID_PREDICTION","NO_COVERAGE" -> covered == 0 && supported == 0 &&
            controls.length() == 0
        "CONTROL_ALERT" -> covered > 0 && control > 0
        "CONTROL_UNCOVERED" -> covered > 0 && control == 0 && !completeControls
        "NOT_RECOVERED" -> covered > 0 && supported == 0 && control == 0 && completeControls
        "PARTIAL" -> supported > 0 && supported < covered && control == 0 && completeControls
        "ONE_EVENT" -> supported == 1 && covered == 1 && control == 0 && completeControls
        "REPEATED" -> supported >= 2 && supported == covered && control == 0 && completeControls
        else -> false
    }
}


/** Compact digest of operands emitted by the actual B gate. This is custody
 * and conditional numerical evidence, not an uncensored family or FAP. */
internal class HunterFixedBGateCapture {
    private class Phase {
        val digest=MessageDigest.getInstance("SHA-256")
        var events=0
        var covered=0
        var supported=0
        var finite=0
        var maximum:Double?=null
        var minimum:Double?=null
    }
    private val byPhase=linkedMapOf<Int,Phase>()
    fun retain(percent:Int, value:HunterGateWindowMeasurement) {
        require(percent in setOf(0,25,50,75) && value.rows>0 && value.hits in 0..value.rows)
        val p=byPhase.getOrPut(percent){Phase()}
        // Fixed-width signed IEEE-754 preimage in the actual event iteration order.
        val raw=ByteBuffer.allocate(77).putInt(percent).putLong(value.cycle)
            .putInt(value.rows).putInt(value.hits)
        for(v in doubleArrayOf(value.baseline,value.noise,value.amplitude,value.rho,value.deficit,value.variance,value.inflation))
            raw.putLong(v.toRawBits())
        raw.put(if(value.supported)1.toByte() else 0.toByte())
        check(!raw.hasRemaining())
        p.digest.update(raw.array());p.events++
        if(value.rows>=2)p.covered++
        if(value.supported)p.supported++
        val denominator=kotlin.math.sqrt(value.variance*value.inflation)
        if(denominator.isFinite()&&denominator>0&&value.deficit.isFinite()) {
            val score=value.deficit/denominator
            if(score.isFinite()){
                p.finite++
                p.maximum=p.maximum?.let{maxOf(it,score)}?:score
                p.minimum=p.minimum?.let{minOf(it,score)}?:score
            }
        }
    }
    fun receipt(check:SectorCheck):JSONObject {
        val phases=org.json.JSONArray()
        for(percent in listOf(0,25,50,75)) {
            val gateControl=check.controls.singleOrNull{it.percent==percent}
            val covered=if(percent==0)check.covered else gateControl?.covered
            val supported=if(percent==0)check.supported else gateControl?.hits
            val p=byPhase[percent]
            if(p==null) {
                phases.put(JSONObject().put("percent",percent).put("status","UNAVAILABLE_NO_GATE_OPERANDS")
                    .put("gateCovered",covered?:JSONObject.NULL).put("gateSupported",supported?:JSONObject.NULL))
                continue
            }
            // Never silently accept a digest for different gate counts.
            require(p.covered==covered && p.supported==supported)
            phases.put(JSONObject().put("percent",percent).put("status","ACTUAL_GATE_OPERANDS_DIGEST")
                .put("gateCovered",p.covered).put("gateSupported",p.supported)
                .put("allEventsIncludingSingletons",p.events).put("finiteConditionalRatios",p.finite)
                .put("nonrepresentableConditionalRatios",p.events-p.finite)
                .put("maxSignedDeficitOverConditionalScale",p.maximum?:JSONObject.NULL)
                .put("minSignedDeficitOverConditionalScale",p.minimum?:JSONObject.NULL)
                .put("operandsSha256",p.digest.digest().joinToString(""){ "%02x".format(it) }))
        }
        return JSONObject().put("scope","ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP")
            .put("layout","BIG_ENDIAN_PERCENT32_CYCLE64_ROW32_HIT32_SEVEN_RAW_BINARY64_SUPPORT8_V1")
            .put("phases",phases).put("completeFamilyStatistic",JSONObject.NULL).put("calibrationEligible",false)
    }
}

/**
 * Store signed binary64 operands, not rounded ppm and not a probability.
 * Null is absence, while raw bits preserve nonfinite arithmetic distinctly.
 */
internal fun morphologyOperandsReceipt(
    operands:com.synthesis.engine.xilon.TessFitsLightCurveEngine.MorphologyOperands,
    result:com.synthesis.engine.xilon.TessFitsLightCurveEngine.OddEvenSecondaryStats
):JSONObject {
    fun raw(x:Double?):Any=x?.toRawBits()?.toString()?:JSONObject.NULL
    fun count(x:Int?):Any=x?:JSONObject.NULL
    fun group(g:com.synthesis.engine.xilon.TessFitsLightCurveEngine.MorphologyGroupOperands?):Any = g?.let {
        JSONObject().put("groups",it.groups).put("rows",it.rows).put("eligibleEvents",it.eligibleEvents)
            .put("eligibleRows",it.eligibleRows).put("averageBits",raw(it.average)).put("scatterBits",raw(it.scatter))
            .put("propagatedBits",raw(it.propagated)).put("dropBits",raw(it.drop)).put("error2Bits",raw(it.error2))
            .put("estimable",it.estimable)
    }?:JSONObject.NULL
    return JSONObject().put("scope","ACTUAL_MORPHOLOGY_OPERANDS_NOT_FAP")
        .put("status",operands.status).put("calibrationEligible",false)
        .put("inputRows",operands.inputRows).put("orderedRows",count(operands.orderedRows))
        .put("primaryRows",count(operands.primaryRows)).put("secondaryRows",count(operands.secondaryRows))
        .put("outsideRows",count(operands.outsideRows))
        .put("baselineBits",raw(operands.baseline)).put("referenceBits",raw(operands.reference))
        .put("varianceBits",raw(operands.variance)).put("cadenceBits",raw(operands.cadence))
        .put("crossBits",raw(operands.cross)).put("powerBits",raw(operands.power))
        .put("adjacentPairs",count(operands.adjacentPairs)).put("rhoBits",raw(operands.rho))
        .put("inflationBits",raw(operands.inflation)).put("outsideMeanVarianceBits",raw(operands.outsideMeanVariance))
        .put("odd",group(operands.odd)).put("even",group(operands.even)).put("secondary",group(operands.secondary))
        .put("oddDepthPpmBits",raw(result.oddDepthPpm)).put("evenDepthPpmBits",raw(result.evenDepthPpm))
        .put("oddEvenSigmaDiffBits",raw(result.oddEvenSigmaDiff)).put("secondaryDepthPpmBits",raw(result.secondaryDepthPpm))
        .put("secondarySnrBits",raw(result.secondarySnr)).put("secondaryErrorPpmBits",raw(result.secondaryErrorPpm))
        .put("vetoPass",com.synthesis.engine.xilon.PlanetHunterPolicy.passesVeto(result.oddEvenSigmaDiff,result.secondarySnr))
}

/** Reconstruct the original morphology scalar return from the retained aggregates.
 * The SHA binds the source series separately; this checks internal numerical custody,
 * not astrophysical truth, statistical calibration, or completeness of a former run. */
internal fun validMorphologyOperandsReceipt(e:JSONObject):Boolean {
    fun raw(o:JSONObject,k:String):Double? {
        require(o.has(k))
        if(o.isNull(k))return null
        val s=o.get(k) as String
        val bits=s.toLong();require(bits.toString()==s)
        return Double.fromBits(bits)
    }
    fun count(o:JSONObject,k:String):Int? {
        require(o.has(k))
        if(o.isNull(k))return null
        return requireNotNull(rankCount(o,k))
    }
    fun same(a:Double?,b:Double?):Boolean = a?.toBits()==b?.toBits()
    return try {
        require(e.getString("scope")=="ACTUAL_MORPHOLOGY_OPERANDS_NOT_FAP" && e.get("calibrationEligible")==false)
        val rows=checkNotNull(count(e,"inputRows"))
        val ordered=count(e,"orderedRows")
        val nPrimary=count(e,"primaryRows");val nSecondary=count(e,"secondaryRows");val nOutside=count(e,"outsideRows")
        require(ordered==null||ordered in 0..rows)
        if(nPrimary!=null||nSecondary!=null||nOutside!=null) {
            require(ordered!=null&&nPrimary!=null&&nSecondary!=null&&nOutside!=null&&
                nPrimary.toLong()+nSecondary+nOutside==ordered.toLong())
        }
        val baseline=raw(e,"baselineBits");val ref=raw(e,"referenceBits");val variance=raw(e,"varianceBits")
        val cadence=raw(e,"cadenceBits");val cross=raw(e,"crossBits");val power=raw(e,"powerBits")
        val pairs=count(e,"adjacentPairs");val rho=raw(e,"rhoBits");val inflation=raw(e,"inflationBits")
        val outsideVar=raw(e,"outsideMeanVarianceBits")
        data class Estimate(val drop:Double,val error2:Double)
        data class Group(val rows:Int,val estimate:Estimate?)
        fun group(key:String):Group {
            val x=e.getJSONObject(key)
            val g=checkNotNull(count(x,"groups"));val n=checkNotNull(count(x,"rows"))
            val eligible=checkNotNull(count(x,"eligibleEvents"));val used=checkNotNull(count(x,"eligibleRows"))
            require(eligible<=g&&used<=n&&g<=n&&2L*eligible<=used.toLong()&&n-used==g-eligible)
            val avg=raw(x,"averageBits");val scatter=raw(x,"scatterBits");val propagated=raw(x,"propagatedBits")
            val drop=raw(x,"dropBits");val error2=raw(x,"error2Bits")
            val estimable=x.get("estimable");require(estimable is Boolean)
            if(eligible<2) {
                require(!estimable&&avg==null&&scatter==null&&propagated==null&&drop==null&&error2==null)
                return Group(n,null)
            }
            require(avg!=null&&scatter!=null&&propagated!=null&&drop!=null&&error2!=null&&baseline!=null)
            val expectedError=kotlin.math.max(scatter,propagated)
            require(same(drop,baseline-avg)&&same(error2,expectedError))
            val valid=avg.isFinite()&&error2.isFinite()&&error2>0.0
            require(estimable==valid)
            return Group(n,if(valid)Estimate(drop,error2)else null)
        }
        var oddDepth:Double?=null;var evenDepth:Double?=null;var oddEven:Double?=null
        var secDepth:Double?=null;var secSnr:Double?=null;var secError:Double?=null
        if(e.getString("status")=="PARTITION_AND_ESTIMATES_RETURNED") {
            require(baseline!=null&&ref!=null&&variance!=null&&baseline.isFinite()&&ref.isFinite()&&
                ref>0&&variance.isFinite()&&same(ref,1+baseline)&&nOutside!=null&&nOutside>=10&&
                nPrimary!=null&&nSecondary!=null&&cadence!=null&&cross!=null&&power!=null&&pairs!=null&&
                pairs<nOutside&&rho!=null&&inflation!=null)
            val expectedRho=if(power>0.0)(cross/power).coerceIn(0.0,0.9) else 0.0
            require(same(rho,expectedRho)&&same(inflation,(1.0+rho)/(1.0-rho)))
            val oddGroup=group("odd");val evenGroup=group("even");val secGroup=group("secondary")
            require(oddGroup.rows.toLong()+evenGroup.rows==nPrimary.toLong()&&secGroup.rows==nSecondary)
            val odd=oddGroup.estimate;val even=evenGroup.estimate;val sec=secGroup.estimate
            fun ppm(x:Estimate?)=x?.let { it.drop.coerceAtLeast(0.0)/ref*1e6 }?.takeIf{it.isFinite()&&it<1e6}
            oddDepth=ppm(odd);evenDepth=ppm(even);secDepth=ppm(sec)
            oddEven=if(odd!=null&&even!=null&&oddDepth!=null&&evenDepth!=null)
                kotlin.math.abs(odd.drop-even.drop)/kotlin.math.sqrt(odd.error2+even.error2) else null
            if(sec!=null&&secDepth!=null) {
                require(outsideVar!=null)
                val den=kotlin.math.sqrt(sec.error2+outsideVar)
                secSnr=sec.drop.coerceAtLeast(0.0)/den
                secError=(den/ref*1e6).takeIf{it.isFinite()&&it>0}
            } else require(outsideVar==null)
        } else {
            require(e.getString("status") in setOf("INSUFFICIENT_INPUT_OR_NONPOSITIVE_PERIOD","INVALID_GEOMETRY",
                "INVALID_CYCLE_PARTITION_INCOMPLETE","INSUFFICIENT_OUTSIDE_ROWS","INVALID_REFERENCE","INVALID_VARIANCE")&&
                listOf("odd","even","secondary").all{e.has(it)&&e.isNull(it)}&&cadence==null&&cross==null&&power==null&&
                rho==null&&inflation==null&&outsideVar==null&&pairs==null)
            when(e.getString("status")) {
                "INSUFFICIENT_INPUT_OR_NONPOSITIVE_PERIOD","INVALID_GEOMETRY" ->
                    require(ordered==null&&nPrimary==null&&nSecondary==null&&nOutside==null&&baseline==null&&ref==null&&variance==null)
                "INVALID_CYCLE_PARTITION_INCOMPLETE" ->
                    require(ordered!=null&&nPrimary==null&&nSecondary==null&&nOutside==null&&baseline==null&&ref==null&&variance==null)
                "INSUFFICIENT_OUTSIDE_ROWS" ->
                    require(nOutside!=null&&nOutside<10&&baseline==null&&ref==null&&variance==null)
                "INVALID_REFERENCE" ->
                    require(nOutside!=null&&nOutside>=10&&baseline!=null&&ref!=null&&same(ref,1+baseline)&&
                        (!ref.isFinite()||ref<=0.0)&&variance==null)
                "INVALID_VARIANCE" ->
                    require(nOutside!=null&&nOutside>=10&&baseline!=null&&ref!=null&&ref.isFinite()&&ref>0.0&&
                        same(ref,1+baseline)&&variance!=null&&!variance.isFinite())
            }
        }
        require(same(oddDepth,raw(e,"oddDepthPpmBits"))&&same(evenDepth,raw(e,"evenDepthPpmBits"))&&
            same(oddEven,raw(e,"oddEvenSigmaDiffBits"))&&same(secDepth,raw(e,"secondaryDepthPpmBits"))&&
            same(secSnr,raw(e,"secondarySnrBits"))&&same(secError,raw(e,"secondaryErrorPpmBits"))&&
            e.get("vetoPass")==com.synthesis.engine.xilon.PlanetHunterPolicy.passesVeto(oddEven,secSnr))
        true
    } catch(_:Exception){false}
}

/** Conditional fixed-clock two-mean contrast, using the actual admitted series.
 * Research custody only: no B fit, no threshold, no selection and no p-value.
 * The caller binds this to the existing sealed rank or fixed-gate route identity.
 */
internal fun fixedDiagonalContrastResearch(
    rows:List<RawFitsCadence>, epoch:Double, period:Double, hours:Double,
    checkActive:()->Unit
):JSONObject {
    val result=JSONObject().put("scope","FIXED_CLOCK_DIAGONAL_CONTRAST_RESEARCH_V1")
        .put("calibrationEligible",false).put("wholeFamilyMaximum",JSONObject.NULL)
        .put("geometryRefitted",false).put("rows",rows.size)
        .put("periodBits",period.toRawBits().toString()).put("epochBits",epoch.toRawBits().toString())
        .put("durationHoursBits",hours.toRawBits().toString())
    fun unavailable(reason:String)=result.put("status",reason).put("phases",JSONObject.NULL)
    if(!period.isFinite()||period<=0||!epoch.isFinite()||!hours.isFinite()||hours<=0||hours>=6*period||rows.isEmpty())
        return unavailable("UNAVAILABLE_GEOMETRY_OR_INPUT")
    class Sum {
        var value=0.0
        private var c=0.0
        fun add(x:Double){val y=x-c;val t=value+y;c=(t-value)-y;value=t}
    }
    class Group {
        var n=0
        val w=Sum()
        val wy=Sum()
        fun add(weight:Double,y:Double){n++;w.add(weight);wy.add(weight*y)}
    }
    val inside=Array(4){Group()};val outside=Array(4){Group()}
    val phases=intArrayOf(0,25,50,75)
    val clocks=DoubleArray(4){epoch+(phases[it]/100.0)*period}
    val half=hours/(48.0*period)
    var previous=Double.NEGATIVE_INFINITY
    for((i,row) in rows.withIndex()){
        if((i and 2047)==0)checkActive()
        val t=row.btjd;val y=row.detrendedFlux;val e=row.fluxError
        if(!t.isFinite()||t<=previous||!y.isFinite()||e==null||!e.isFinite()||e<=0)
            return unavailable("UNAVAILABLE_INVALID_WEIGHTED_SERIES")
        previous=t
        val w=1.0/(e*e)
        if(!w.isFinite()||w<=0||!(w*y).isFinite())return unavailable("UNAVAILABLE_NONREPRESENTABLE_WEIGHT")
        for(j in phases.indices){
            val cycle=(t-clocks[j])/period
            if(!cycle.isFinite()||kotlin.math.abs(cycle)>=4503599627370496.0)
                return unavailable("UNAVAILABLE_NONREPRESENTABLE_CYCLE")
            val fraction=cycle-kotlin.math.floor(cycle+0.5)
            (if(fraction>=-half&&fraction<half)inside[j] else outside[j]).add(w,y)
        }
    }
    checkActive()
    val values=org.json.JSONArray()
    for(j in phases.indices){
        val a=inside[j];val b=outside[j];val wi=a.w.value;val wo=b.w.value
        val rec=JSONObject().put("percent",phases[j]).put("insideRows",a.n).put("outsideRows",b.n)
        if(a.n==0||b.n==0){values.put(rec.put("status","UNAVAILABLE_EMPTY_PARTITION"));continue}
        val depth=b.wy.value/wo-a.wy.value/wi
        val variance=(1.0/wi)+(1.0/wo)
        val q=depth*depth/variance
        if(!wi.isFinite()||!wo.isFinite()||wi<=0||wo<=0||!depth.isFinite()||
            !variance.isFinite()||variance<=0||!q.isFinite()){
            values.put(rec.put("status","UNAVAILABLE_NONREPRESENTABLE_CONTRAST"));continue
        }
        values.put(rec.put("status","FINITE_CONDITIONAL_CONTRAST")
            .put("insideWeight",wi).put("outsideWeight",wo).put("signedDepth",depth)
            .put("conditionalVariance",variance).put("diagonalContrastQ",q))
    }
    return result.put("status","FIXED_CLOCK_PHASE_CONTRASTS_RECORDED").put("phases",values)
}

/** Fixed-A Kotlin alternative review. Geometry comes from the same sealed
 * result as the native path; A and B morphology predicates are unchanged. */
internal fun evaluateSealedKotlinTrial(
    geometry: JSONObject,
    discovery: List<RawFitsCadence>, holdout: List<RawFitsCadence>,
    checkActive: () -> Unit,
    morphologyPass: (List<RawFitsCadence>, Double, Double, Double) -> Boolean
): JSONObject = evaluateSealedKotlinTrial(geometry,discovery,holdout,checkActive,false,morphologyPass)

internal fun evaluateSealedKotlinTrial(
    geometry: JSONObject,
    discovery: List<RawFitsCadence>, holdout: List<RawFitsCadence>,
    checkActive: () -> Unit,
    captureWindowEvidence: Boolean,
    morphologyPass: (List<RawFitsCadence>, Double, Double, Double) -> Boolean
): JSONObject {
    val period = geometry.getDouble("periodDays")
    val epoch = geometry.getDouble("epochBtjd")
    val hours = geometry.getDouble("durationHours")
    val depth = geometry.getDouble("depthPpm")
    val capture=if(captureWindowEvidence) HunterFixedBGateCapture() else null
    val check = predictSector(holdout, epoch, period, hours, depth/1e6,capture?.let { it::retain })
    checkActive()
    val av = morphologyPass(discovery,period,epoch,hours)
    checkActive()
    val bv = morphologyPass(holdout,period,epoch,hours)
    checkActive()
    return JSONObject().put("trialPeriodDays",period).put("epochBtjd",epoch)
        .put("durationHours",hours).put("depthPpm",depth)
        .put("holdoutControlHits",check.control).put("hasControlCoverage",check.hasControlCoverage)
        .put("B_phaseControls",fixedRankHoldoutControls(check))
        .put("holdoutStatus",check.status).put("holdoutCovered",check.covered).put("holdoutSupported",check.supported)
        .put("A_morphologyPass",av).put("B_morphologyPass",bv)
        .put("pooledConditionalEvidenceStatus","NOT_EVALUATED_IN_ALTERNATIVE_RANK_RECEIPT")
        .also { if(capture!=null)it.put("B_gateWindowEvidence",capture.receipt(check).put("researchDiagonalContrast",fixedDiagonalContrastResearch(holdout,epoch,period,hours,checkActive))) }
}

/** Fixed-A native review from a sealed JSON geometry; no call to the fitter. */
internal fun evaluateSealedNativeTrial(
    geometry: JSONObject,
    discovery: List<RawFitsCadence>, holdout: List<RawFitsCadence>,
    check: () -> Unit,
    morphologyPass: (List<RawFitsCadence>, Double, Double, Double) -> Boolean
): JSONObject = evaluateSealedNativeTrial(geometry,discovery,holdout,check,false,morphologyPass)

internal fun evaluateSealedNativeTrial(
    geometry: JSONObject,
    discovery: List<RawFitsCadence>, holdout: List<RawFitsCadence>,
    check: () -> Unit,
    captureWindowEvidence: Boolean,
    morphologyPass: (List<RawFitsCadence>, Double, Double, Double) -> Boolean
): JSONObject {
    val period = geometry.getDouble("periodDays")
    val epoch = geometry.getDouble("epochBtjd")
    val hours = geometry.getDouble("durationHours")
    val depth = geometry.getDouble("relativeDepth")
    val capture=if(captureWindowEvidence) HunterFixedBGateCapture() else null
    val validation = predictSector(holdout, epoch, period, hours, depth,capture?.let { it::retain })
    check()
    val av = morphologyPass(discovery, period, epoch, hours)
    check()
    val bv = morphologyPass(holdout, period, epoch, hours)
    check()
    return JSONObject(geometry.toString())
        .put("fixedBStatus",validation.status).put("coveredB",validation.covered)
        .put("supportedB",validation.supported).put("controlB",validation.control)
        .put("B_controlCoverage",validation.hasControlCoverage)
        .put("B_phaseControls",fixedRankHoldoutControls(validation))
        .put("A_morphologyPass",av).put("B_morphologyPass",bv)
        .also { if(capture!=null)it.put("B_gateWindowEvidence",capture.receipt(validation).put("researchDiagonalContrast",fixedDiagonalContrastResearch(holdout,epoch,period,hours,check))) }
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

/** Actual cumulative mask membership in original row order. No data are refitted.
 * Raw A/B products remain the reconstruction source; this is a compact commitment. */
internal class HunterResidualMaskCapture(private val maskCount:Int) {
    private val digest=MessageDigest.getInstance("SHA-256")
    private val bytes=ByteBuffer.allocate(16)
    private val counts=IntArray(maskCount)
    private var visited=0
    private var retained=0
    fun retain(index:Int,row:RawFitsCadence,firstMask:Int) {
        require(index==visited&&firstMask in -1 until maskCount)
        bytes.clear();bytes.putInt(index).putInt(firstMask).putLong(row.btjd.toRawBits())
        digest.update(bytes.array());visited++
        if(firstMask<0)retained++ else counts[firstMask]++
    }
    fun receipt(original:List<RawFitsCadence>,previous:List<RawFitsCadence>,next:List<RawFitsCadence>,
        gate:com.synthesis.engine.xilon.HunterResiduals.ResidualGate,check:()->Unit):JSONObject {
        require(visited==original.size&&retained==next.size&&counts.sum().toLong()+retained==visited.toLong())
        val first=next.firstOrNull()?.btjd;val last=next.lastOrNull()?.btjd
        val span=if(first!=null&&last!=null)last-first else null
        fun raw(x:Double?):Any=x?.toRawBits()?.toString()?:JSONObject.NULL
        return JSONObject().put("scope","ACTUAL_CUMULATIVE_MASK_MEMBERSHIP_NOT_FAP")
            .put("layout","BIG_ENDIAN_ORIGINAL_INDEX32_FIRST_MATCHED_MASK32_BTJD_RAW64_V1")
            .put("originalRows",original.size).put("previousRows",previous.size).put("remainingRows",next.size)
            .put("firstRemainingBtjdBits",raw(first)).put("lastRemainingBtjdBits",raw(last)).put("remainingSpanDaysBits",raw(span))
            .put("firstMatchCounts",org.json.JSONArray(counts.toList())).put("membershipSha256",digest.digest().joinToString(""){"%02x".format(it)})
            .put("originalCadenceOrderSha256",HunterTargetOutcomeReceipt.cadenceOrderSha256(original,check))
            .put("previousCadenceOrderSha256",HunterTargetOutcomeReceipt.cadenceOrderSha256(previous,check))
            .put("remainingCadenceOrderSha256",HunterTargetOutcomeReceipt.cadenceOrderSha256(next,check))
            .put("gate",gate.name).put("calibrationEligible",false)
    }
}

internal fun validResidualMaskOperands(e:JSONObject,maskCount:Int):Boolean {
    fun raw(k:String):Double? {require(e.has(k));if(e.isNull(k))return null
        val s=e.get(k) as String;val bits=s.toLong();require(bits.toString()==s);return Double.fromBits(bits)}
    return try {
        require(e.getString("scope")=="ACTUAL_CUMULATIVE_MASK_MEMBERSHIP_NOT_FAP"&&
            e.getString("layout")=="BIG_ENDIAN_ORIGINAL_INDEX32_FIRST_MATCHED_MASK32_BTJD_RAW64_V1"&&
            e.get("calibrationEligible")==false&&maskCount>0)
        val original=checkNotNull(rankCount(e,"originalRows"));val previous=checkNotNull(rankCount(e,"previousRows"))
        val next=checkNotNull(rankCount(e,"remainingRows"))
        require(previous<=original&&next<=previous)
        val counts=e.getJSONArray("firstMatchCounts");require(counts.length()==maskCount)
        var removed=0L
        for(i in 0 until maskCount) {
            val x=counts.get(i) as Number;val d=x.toDouble()
            require(d.isFinite()&&d>=0&&d<=Int.MAX_VALUE&&d==d.toInt().toDouble());removed+=d.toInt()
        }
        require(removed+next==original.toLong()&&listOf("membershipSha256","originalCadenceOrderSha256",
            "previousCadenceOrderSha256","remainingCadenceOrderSha256").all{e.optString(it).matches(Regex("[0-9a-f]{64}"))})
        val first=raw("firstRemainingBtjdBits");val last=raw("lastRemainingBtjdBits");val span=raw("remainingSpanDaysBits")
        if(next==0)require(first==null&&last==null&&span==null)
        else require(first!=null&&last!=null&&span!=null&&first.isFinite()&&last.isFinite()&&last>=first&&
            (if(next==1)first==last else last>first)&&span.toRawBits()==(last-first).toRawBits())
        require(e.getString("gate")==com.synthesis.engine.xilon.HunterResiduals.residualGateFromOperands(
            next,previous,original,span).name)
        true
    }catch(_:Exception){false}
}

/** Link every newly retained residual transition to the actual before/after grid
 * cadence order and cumulative mask digest. Older absent operands remain absent. */
internal fun verifyResidualTransitionBindings(record:JSONObject):Boolean {
    return try {
        // A pre-extension receipt may lack the trace; do not pretend it has
        // new evidence and do not break historical custody compatibility.
        val trace=record.optJSONObject("analysisLaneTrace")?:return !record.has("analysisLaneTrace")
        val lanes=trace.getJSONArray("lanes")
        val grids=record.getJSONArray("completedGrids")
        val gridRows=(0 until grids.length()).map{grids.getJSONObject(it)}
        val laneRows=(0 until lanes.length()).map{lanes.getJSONObject(it)}
        val transitions=laneRows.filter{it.optString("lane")=="RESIDUAL_CONTINUATION"&&it.optString("status")=="MASK_DATA_POLICY_EVALUATED"}.sortedBy{it.getInt("pass")}
        val seen=mutableSetOf<Int>()
        var previousTransition:JSONObject?=null
        for(row in transitions) {
            val p=row.getInt("pass");require(p>0&&seen.add(p))
            val d=row.getJSONObject("detail")
            val e=d.optJSONObject("maskResearchEvidence")?:continue // cannot retroactively certify legacy
            require(e.getString("scope")=="ACTUAL_RESIDUAL_TRANSITION_NOT_FAP"&&e.get("calibrationEligible")==false&&
                e.getInt("pass")==p&&e.getInt("maskCount")==p)
            val a=e.getJSONObject("A");val b=e.getJSONObject("B")
            require(validResidualMaskOperands(a,p)&&validResidualMaskOperands(b,p))
            for((side,operand) in listOf("A" to a,"B" to b)) {
                require(d.getInt("remaining$side")==operand.getInt("remainingRows")&&d.getString("gate$side")==operand.getString("gate"))
                if(p==1)require(operand.getInt("originalRows")==operand.getInt("previousRows")&&
                    operand.getString("originalCadenceOrderSha256")==operand.getString("previousCadenceOrderSha256"))
                val prev=previousTransition?.optJSONObject(side)
                if(prev!=null&&previousTransition?.optInt("pass")==p-1)
                    require(prev.getInt("remainingRows")==operand.getInt("previousRows")&&
                        prev.getString("remainingCadenceOrderSha256")==operand.getString("previousCadenceOrderSha256")&&
                        prev.getString("originalCadenceOrderSha256")==operand.getString("originalCadenceOrderSha256"))
            }
            val maskRoster=e.getJSONArray("maskSequence")
            require(maskRoster.length()==p&&HunterTargetOutcomeReceipt.canonicalEvidenceSha256(maskRoster)==e.getString("maskSequenceSha256")&&
                HunterTargetOutcomeReceipt.canonicalEvidenceSha256(maskRoster.getJSONObject(p-1))==
                    HunterTargetOutcomeReceipt.canonicalEvidenceSha256(d.getJSONObject("maskBits")))
            val prior=org.json.JSONArray((0 until p-1).map{maskRoster.getJSONObject(it)})
            require(HunterTargetOutcomeReceipt.canonicalEvidenceSha256(prior)==e.getString("previousMaskSequenceSha256"))
            if(previousTransition?.optInt("pass")==p-1)
                require(previousTransition?.optString("maskSequenceSha256")==e.getString("previousMaskSequenceSha256"))
            val current=gridRows.filter{it.getInt("pass")==p}
            require(current.isNotEmpty())
            fun bind(grid:JSONObject,op:JSONObject,prefix:String,countField:String,shaField:String,maskSha:String) {
                val g=grid.getJSONObject("gridExecutionScope")
                require(g.getString("appliedMaskSequenceSha256")==maskSha&&
                    g.getInt("residual${prefix}Cadences")==op.getInt(countField)&&
                    g.getString("residual${prefix}CadenceOrderSha256")==op.getString(shaField))
            }
            current.forEach{g->
                bind(g,a,"Discovery","previousRows","previousCadenceOrderSha256",e.getString("previousMaskSequenceSha256"))
                bind(g,b,"Validation","previousRows","previousCadenceOrderSha256",e.getString("previousMaskSequenceSha256"))
            }
            val next=gridRows.filter{it.getInt("pass")==p+1}
            val continuation=a.getString("gate")=="WITHIN"&&b.getString("gate")=="WITHIN"
            val end=laneRows.single{it.optString("lane")=="PASS_BRANCH_END"&&it.getInt("pass")==p}
            require(end.getString("status")==if(continuation)"RESIDUAL_CONTINUES" else "WORKER_BRANCH_RETURNED")
            require(end.getJSONObject("detail").getString("reason")==if(continuation)"RESIDUAL_MASK_POLICY_WITHIN" else "RESIDUAL_INSUFFICIENT")
            if(!continuation)require(next.isEmpty())
            next.forEach{g->
                bind(g,a,"Discovery","remainingRows","remainingCadenceOrderSha256",e.getString("maskSequenceSha256"))
                bind(g,b,"Validation","remainingRows","remainingCadenceOrderSha256",e.getString("maskSequenceSha256"))
            }
            previousTransition=e
        }
        true
    }catch(_:Exception){false}
}
